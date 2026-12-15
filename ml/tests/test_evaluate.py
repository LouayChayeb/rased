from rased_ml import evaluate
from rased_ml.generator import NORMAL, SCENARIOS


def test_outcome_countsSeriesCaughtByAnyHold_andFalseHoldsPer1000(monkeypatch):
    class P:
        def __init__(self, scenario, series_id):
            self.scenario, self.series_id = scenario, series_id

    payments = [P(NORMAL, None) for _ in range(1000)] + [P("structuring", "s1")] * 3 + [P("structuring", "s2")] * 2
    held = [i < 2 for i in range(1000)] + [False, True, False] + [False, False]
    outcome = evaluate._outcome(payments, held)
    assert outcome.caught["structuring"] == (1, 2)
    assert outcome.false_holds_per_1000 == 2.0
    assert set(outcome.caught) == set(SCENARIOS)


def test_report_comparesRulesAndModel_andStatesADecision():
    report = evaluate.run(customers=120, days=10)
    assert "| Rules (`rules-v1`) |" in report
    assert f"| Rules + model ≥ {evaluate.CHOSEN} |" in report
    assert "Keep the model" in report or "Keep the model off" in report
