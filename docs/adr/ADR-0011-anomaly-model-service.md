# ADR-0011: Anomaly model as a separate Python service, kept only if it beats rules

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** FR-MON-04, NFR-ML-01

## Context
"I added machine learning" with no numbers is worthless. An analyst can't act on "score 0.87". A model that silently degrades is worse than none. Python has the best ML tooling; the main app is Java.

## Decision
- Small **Python service** (FastAPI, recommendation) with one `POST /score` endpoint, called by `monitoring` with a short timeout; failure → fail closed (ADR-0003).
- **Training data:** a seeded generator creates fake customers with normal behaviour plus injected scenarios (structuring, sudden velocity, new high-risk country): labelled ground truth.
- **Keep it only if it adds catches** over the plain rules on the same data (precision and recall compared).
- **Explain:** top reasons per score (feature contributions).
- **Version** the model; store the version in every decision; track **drift** (how far live inputs move from training data) as a Prometheus metric.
- Write a one-page **model card** (purpose, data, results, limits).
- This is the **first feature to cut** if the schedule slips.

## Alternatives considered
| Option | Why not |
|---|---|
| Model inside the JVM (ONNX/Tribuo) | Possible later; Python is faster to build and evaluate |
| No model at all | Acceptable fallback if it doesn't beat rules; documented honestly |

## Consequences
- One more container; one more fail-closed dependency.
- If the model doesn't beat the rules, it is disabled and the evaluation report says so. That is a valid, honest result.

## How we'll know it was right
TC-20: evaluation report in `ml/` with rules-vs-model comparison, and the model card in `docs/`.
