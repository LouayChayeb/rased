from statistics import median

import numpy as np
import pytest
from fastapi.testclient import TestClient

from rased_ml import features
from rased_ml.generator import NORMAL, generate
from rased_ml.model import AnomalyModel, _FlatForest, _matrix


@pytest.fixture(scope="module")
def trained():
    dataset = generate(seed=11, customers=150, days=21)
    txns = [
        features.Txn(p.customer_id, float(p.amount), p.currency, p.creditor_country, p.received_at)
        for p in dataset.payments
    ]
    rows = features.compute(txns)
    return dataset, rows, AnomalyModel.train(rows, seed=11)


def test_scoresAreZeroToOne_withVersionAndAtMostThreeReasons(trained):  # AC-US-19.1
    _, rows, model = trained
    for result in model.score_many(rows[:300]):
        assert 0 <= result.score <= 1
        assert len(result.top_reasons) <= 3
        assert result.model_version == "anomaly-iforest-1.1.0+seed11"


def test_injectedScenarios_scoreFarAboveNormalPayments(trained):
    dataset, rows, model = trained
    scores = model.score_many(rows)
    normal = [s.score for p, s in zip(dataset.payments, scores, strict=True) if p.scenario == NORMAL]
    unusual = [s.score for p, s in zip(dataset.payments, scores, strict=True) if p.scenario != NORMAL]
    assert median(normal) < 0.7
    assert median(unusual) > 0.9


def test_reasonsName_whatIsUnusual(trained):
    _, rows, model = trained
    typical = dict(rows[0])
    big = typical | {"amountVsUsual": 3.4, "logAmount": typical["logAmount"] + 3.4}
    result = model.score(big)
    assert result.top_reasons[0].feature == "amountVsUsual"
    assert sum(r.contribution for r in result.top_reasons) <= 1.0001


def test_trainingIsDeterministic(trained):
    _, rows, model = trained
    again = AnomalyModel.train(rows, seed=11)
    assert again.score_many(rows[:50]) == model.score_many(rows[:50])


def test_saveAndLoad(tmp_path, trained):
    _, rows, model = trained
    model.save(tmp_path / "m.pkl")
    assert AnomalyModel.load(tmp_path / "m.pkl").score(rows[0]) == model.score(rows[0])


def test_service_scoresAndRefusesUnknownFields(tmp_path, monkeypatch, trained):
    _, rows, model = trained
    model.save(tmp_path / "m.pkl")
    monkeypatch.setenv("MODEL_PATH", str(tmp_path / "m.pkl"))
    from rased_ml.service import app

    with TestClient(app) as client:
        ok = client.post("/score", json={"features": rows[0]})
        assert ok.status_code == 200
        body = ok.json()
        assert set(body) == {"score", "topReasons", "modelVersion"}
        assert body["modelVersion"] == model.version

        assert client.post("/score", json={"features": rows[0] | {"name": "x"}}).status_code == 422
        missing = {k: v for k, v in rows[0].items() if k != "txCount1h"}
        assert client.post("/score", json={"features": missing}).status_code == 422
        assert client.get("/health").json()["status"] == "UP"


def test_service_metrics_showDriftOnceEnoughPayments(tmp_path, monkeypatch, trained):
    _, rows, model = trained
    model.save(tmp_path / "m.pkl")
    monkeypatch.setenv("MODEL_PATH", str(tmp_path / "m.pkl"))
    from rased_ml.service import app

    with TestClient(app) as client:
        assert "rased_anomaly_feature_psi" not in client.get("/metrics").text
        for row in rows[:120]:
            client.post("/score", json={"features": row})
        text = client.get("/metrics").text
        assert f'rased_anomaly_scored_total{{model="{model.version}"}} 120' in text
        assert 'feature="amountVsUsual"' in text


def test_flatForest_givesScikitLearnsNumbers(trained):  # T-6.1: same scores, 50x faster
    _, rows, model = trained
    rng = np.random.default_rng(3)
    x = np.vstack(
        [
            _matrix(rows),
            # Far outside the training data too: every tree's deepest and shallowest paths.
            rng.uniform(-5, 60, size=(2000, len(features.FEATURES))),
        ]
    )
    expected = -model._forest.score_samples(x)
    got = _FlatForest(model._forest).unusual(x)
    np.testing.assert_allclose(got, expected, rtol=0, atol=1e-12)


def test_flatForest_isNotSaved(trained, tmp_path):
    _, rows, model = trained
    model.score_many(rows[:5])
    model.save(tmp_path / "model.pkl")
    loaded = AnomalyModel.load(tmp_path / "model.pkl")
    assert not hasattr(loaded, "_flat")
    assert loaded.score_many(rows[:5]) == model.score_many(rows[:5])
