import numpy as np

from rased_ml.drift import BUCKETS, DriftMonitor, Reference

FEATURES = ("amount", "flag")


def _data(rng, n, shift=0.0, flag_share=0.1):
    return np.column_stack([rng.normal(100 + shift, 10, n), (rng.random(n) < flag_share).astype(float)])


def _monitor(train, recent):
    monitor = DriftMonitor(Reference.fit(FEATURES, train), window=len(recent))
    for a, f in recent:
        monitor.observe({"amount": a, "flag": f})
    return monitor


def test_samePopulation_hasNoDrift():
    rng = np.random.default_rng(1)
    psi = _monitor(_data(rng, 5000), _data(rng, 2000)).psi()
    assert psi["amount"] < 0.1
    assert psi["flag"] < 0.1


def test_shiftedAmounts_driftAboveRetrainLevel_onlyForThatFeature():
    rng = np.random.default_rng(2)
    psi = _monitor(_data(rng, 5000), _data(rng, 2000, shift=15)).psi()
    assert psi["amount"] > 0.25
    assert psi["flag"] < 0.1


def test_yesNoFlag_becomingCommon_isDrift():
    rng = np.random.default_rng(3)
    psi = _monitor(_data(rng, 5000), _data(rng, 2000, flag_share=0.5)).psi()
    assert psi["flag"] > 0.25


def test_tooFewPayments_noFigureYet_andWindowKeepsOnlyTheLatest():
    rng = np.random.default_rng(4)
    monitor = DriftMonitor(Reference.fit(FEATURES, _data(rng, 1000)), window=BUCKETS * 10)
    for _ in range(BUCKETS * 10 - 1):
        monitor.observe({"amount": 100.0, "flag": 0.0})
    assert monitor.psi() is None
    assert "rased_anomaly_feature_psi" not in monitor.prometheus("m")
    for _ in range(50):
        monitor.observe({"amount": 100.0, "flag": 0.0})
    assert monitor.window_size() == BUCKETS * 10
    assert monitor.scored_total == BUCKETS * 10 + 49
