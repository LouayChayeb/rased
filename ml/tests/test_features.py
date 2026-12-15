from datetime import UTC, datetime, timedelta

import pytest

from rased_ml.features import FEATURES, Txn, compute

T0 = datetime(2026, 11, 2, 9, 0, tzinfo=UTC)


def txn(amount, minutes, customer="C-1", country="TN", currency="TND"):
    return Txn(customer, amount, currency, country, T0 + timedelta(minutes=minutes))


def test_everyFeatureIsComputed():
    (row,) = compute([txn(100, 0)])
    assert tuple(row) == FEATURES


def test_amountVsUsual_needsThreeEarlierPayments():
    rows = compute([txn(100, 0), txn(100, 1), txn(100, 2), txn(2700, 3)])
    assert rows[2]["amountVsUsual"] == 0.0
    assert rows[3]["amountVsUsual"] == pytest.approx(3.2958, abs=1e-4)  # ln(27)


def test_counts_useWindowsThatEndAtThePayment():
    rows = compute([txn(10, 0), txn(10, 30), txn(10, 61), txn(10, 60 * 24 + 1)])
    assert [r["txCount1h"] for r in rows] == [1, 2, 2, 1]
    assert [r["txCount24h"] for r in rows] == [1, 2, 3, 3]  # the first one is 24 h old: out


def test_nearLimitCount_isSixHours_andTndOnly():
    rows = compute([txn(4900, 0), txn(4900, 120, currency="EUR"), txn(4999.999, 240), txn(5000, 300), txn(4500, 361)])
    assert [r["nearLimitCount6h"] for r in rows] == [1, 1, 2, 2, 2]


def test_newCountry_andNight():
    rows = compute([txn(10, 0), txn(10, 1, country="IR"), txn(10, 2, country="IR")])
    assert [r["newCountry"] for r in rows] == [1, 1, 0]
    night = compute([Txn("C-2", 10, "TND", "TN", datetime(2026, 11, 2, 3, 0, tzinfo=UTC))])
    assert night[0]["isNight"] == 1.0


def test_customersAreKeptApart():
    rows = compute([txn(10, 0, customer="A"), txn(10, 1, customer="B")])
    assert [r["txCount1h"] for r in rows] == [1, 1]


def test_goldenFile_isWhatTheBackendChecksToo():
    # backend/src/test/.../AnomalyFeaturesTest reads the same file: the two definitions can't drift.
    import json
    from pathlib import Path

    golden = json.loads((Path(__file__).parent / "fixtures" / "features-golden.json").read_text(encoding="utf-8"))
    txns = [
        Txn(
            p["customer"],
            float(p["amount"]),
            p["currency"],
            p["creditorCountry"],
            datetime.fromisoformat(p["at"].replace("Z", "+00:00")),
        )
        for p in golden["payments"]
    ]
    for row, p in zip(compute(txns), golden["payments"], strict=True):
        assert row == pytest.approx(p["features"], abs=1e-6)
