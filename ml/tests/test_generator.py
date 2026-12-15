import json
import re
from collections import defaultdict
from datetime import timedelta
from decimal import Decimal

import pytest

from rased_ml.generator import HIGH_RISK_COUNTRIES, NORMAL, SCENARIOS, generate
from rased_ml.io import api_body, read_csv, write_csv, write_jsonl


@pytest.fixture(scope="module")
def dataset():
    return generate(seed=7, customers=200, days=21)


def series(dataset):
    by_series = defaultdict(list)
    for p in dataset.payments:
        if p.scenario != NORMAL:
            by_series[p.series_id].append(p)
    return by_series


def test_sameSeed_sameData_otherSeed_otherData(tmp_path):
    a, b = tmp_path / "a.csv", tmp_path / "b.csv"
    write_csv(generate(seed=1, customers=50, days=10).payments, a)
    write_csv(generate(seed=1, customers=50, days=10).payments, b)
    assert a.read_bytes() == b.read_bytes()
    write_csv(generate(seed=2, customers=50, days=10).payments, b)
    assert a.read_bytes() != b.read_bytes()


def test_everyScenarioIsInjected_andLabelled(dataset):
    seen = {p.scenario for p in dataset.payments}
    assert seen == {NORMAL, *SCENARIOS}
    assert all(p.series_id for p in dataset.payments if p.scenario != NORMAL)
    assert all(not p.series_id for p in dataset.payments if p.scenario == NORMAL)


def test_eachScenarioCustomer_hasOneScenarioOnly(dataset):
    per_customer = defaultdict(set)
    for p in dataset.payments:
        if p.scenario != NORMAL:
            per_customer[p.customer_id].add(p.series_id)
    assert all(len(s) == 1 for s in per_customer.values())


def test_structuring_isJustUnderTheLimit_withinAnHour(dataset):
    for payments in series(dataset).values():
        if payments[0].scenario != "structuring":
            continue
        assert 3 <= len(payments) <= 6
        assert all(Decimal("4500") <= p.amount < Decimal("5000") for p in payments)
        assert payments[-1].received_at - payments[0].received_at < timedelta(minutes=60)


def test_slowStructuring_spreadsBeyondTheRuleWindow(dataset):
    for payments in series(dataset).values():
        if payments[0].scenario != "slow_structuring":
            continue
        assert all(Decimal("4500") <= p.amount < Decimal("5000") for p in payments)
        gaps = [b.received_at - a.received_at for a, b in zip(payments, payments[1:], strict=False)]
        assert min(gaps) >= timedelta(minutes=40)


def test_velocityBurst_isManySmallPaymentsInUnder45Minutes(dataset):
    for payments in series(dataset).values():
        if payments[0].scenario != "velocity_burst":
            continue
        assert len(payments) >= 12
        assert payments[-1].received_at - payments[0].received_at <= timedelta(minutes=45)


def test_highRiskCountry_isTheCustomersFirstThere(dataset):
    for payments in series(dataset).values():
        if payments[0].scenario != "new_high_risk_country":
            continue
        (p,) = payments
        assert p.creditor_country in HIGH_RISK_COUNTRIES
        earlier = [
            q for q in dataset.payments if q.customer_id == p.customer_id and q.creditor_country == p.creditor_country
        ]
        assert earlier == [p]


def test_unusualAmount_isFarAboveTheCustomersHabit_atNight(dataset):
    typical = {c.customer_id: c.typical_amount for c in dataset.customers}
    for payments in series(dataset).values():
        if payments[0].scenario != "unusual_amount":
            continue
        (p,) = payments
        assert float(p.amount) >= 15 * typical[p.customer_id] - 0.01
        assert 1 <= p.received_at.hour <= 3


def test_paymentsAreInTimeOrder_andInsideThePeriod(dataset):
    times = [p.received_at for p in dataset.payments]
    assert times == sorted(times)
    assert times[0] >= dataset.start
    assert times[-1] < dataset.start + timedelta(days=dataset.days + 1)


def test_csvRoundTrip_keepsLabels(tmp_path, dataset):
    path = tmp_path / "p.csv"
    write_csv(dataset.payments, path)
    rows = read_csv(path)
    assert len(rows) == len(dataset.payments)
    assert rows[0]["payment_id"] == dataset.payments[0].payment_id
    assert {r["scenario"] for r in rows} == {NORMAL, *SCENARIOS}


def test_apiBodies_passTheIntakeRules(tmp_path, dataset):
    # The same checks as PaymentValidator: account letters/digits up to 34, amount up to 3 decimals.
    account = re.compile(r"[A-Za-z0-9 ]{1,34}")
    amount = re.compile(r"[0-9]{1,15}(\.[0-9]{1,3})?")
    for p in dataset.payments[:500]:
        body = api_body(p)
        assert account.fullmatch(body["debtor"]["account"])
        assert account.fullmatch(body["creditor"]["account"])
        assert amount.fullmatch(body["instructedAmount"]["amount"])
        assert body["channel"] in {"TRANSFER", "WALLET", "CARD"}
        assert len(body["endToEndId"]) <= 35
        assert "scenario" not in json.dumps(body)
    path = tmp_path / "p.jsonl"
    write_jsonl(dataset.payments[:3], path)
    lines = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]
    assert [line["idempotencyKey"] for line in lines] == [p.payment_id for p in dataset.payments[:3]]


def test_tooFewCustomers_isRefused():
    with pytest.raises(ValueError, match="one per scenario"):
        generate(customers=3)
