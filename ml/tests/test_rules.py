"""The cases of the backend's RuleSetTest, against the Python replay of the same rule file."""

from datetime import UTC, datetime, timedelta

from rased_ml.features import Txn
from rased_ml.rules import evaluate, load

RULES = load("rules-v1")
T0 = datetime(2026, 3, 3, 9, 0, tzinfo=UTC)


def run(*payments):
    txns = [Txn("C-1", amount, currency, country, T0 + offset) for amount, currency, country, offset in payments]
    return evaluate(RULES, txns)


def test_readsTheBackendsRuleFile():
    assert RULES.version == "rules-v1"
    assert RULES.lookback == timedelta(hours=24)


def test_fivePaymentsOf4900WithinAnHour_areStructuring():
    hits = run(*[(4900, "TND", "TN", timedelta(minutes=10 * i)) for i in range(5)])
    assert hits[-1] == ["STRUCTURING"]
    assert hits[1] == []
    assert hits[2] == ["STRUCTURING"]


def test_elevenPaymentsWithinAnHour_isVelocity():
    hits = run(*[(100, "TND", "TN", timedelta(minutes=5 * i)) for i in range(11)])
    assert hits[9] == []
    assert hits[10] == ["VELOCITY"]


def test_moreThan50000TndInADay_isVelocity_andTheWindowSlides():
    assert run((30000, "TND", "TN", timedelta(0)), (20000.001, "TND", "TN", timedelta(hours=23)))[-1] == ["VELOCITY"]
    assert run((30000, "TND", "TN", timedelta(0)), (30000, "TND", "TN", timedelta(hours=24)))[-1] == []


def test_firstPaymentToAHighRiskCountry_only():
    hits = run((200, "TND", "IR", timedelta(0)), (200, "TND", "IR", timedelta(days=2)))
    assert hits == [["NEW_HIGH_RISK_COUNTRY"], []]


def test_severalRulesInTheBackendsOrder():
    payments = [(4900, "TND", "TN", timedelta(minutes=i)) for i in range(10)]
    payments.append((4900, "TND", "KP", timedelta(minutes=10)))
    assert run(*payments)[-1] == ["VELOCITY", "STRUCTURING", "NEW_HIGH_RISK_COUNTRY"]
