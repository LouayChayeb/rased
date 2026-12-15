# Model card: Rased anomaly model

One page on what the model is for, what it learned from, how well it does and where it fails (ADR-0011, AC-US-19.3, NFR-ML-01).

| | |
|---|---|
| **Name and version** | `anomaly-iforest-1.1.0+seed42` (stored with every decision, so replay knows which model scored it) |
| **Code** | `ml/rased_ml/` (`features.py`, `model.py`, `service.py`, `drift.py`); served by the `anomaly` container |
| **Type** | Isolation Forest (scikit-learn 1.10.0), 200 trees, 4,096 payments per tree. Unsupervised: it never sees the labels |
| **Owner** | Rased project, reviewed with every change to `ml/` |

## What it is for

It looks at one payment next to the customer's own history and answers "how unusual is this for this customer?" with a score from 0 to 1, its top 3 reasons and its version. At 0.99 or more the backend holds the payment with an `ANOMALY` hit for an analyst. It does **not** decide alone and never clears a payment: it only adds holds on top of the sanctions check and the behaviour rules.

It is **not** for: judging a person, credit or fraud decisions, or any real bank's traffic without being retrained and measured on it.

## Inputs

Seven numbers per payment, computed the same way in Python and in the backend (a shared golden file in `ml/tests/fixtures/` keeps them in step): `logAmount`, `amountVsUsual`, `isNight`, `txCount1h`, `txCount24h`, `nearLimitCount6h`, `newCountry`. No name, account number or country name reaches the model.

## Training data

Fake payments only, from `ml/rased_ml/generator.py` with seed 42: 300 invented customers over 30 days, 11,294 payments. About 3% of customers get one injected pattern each (structuring, slow structuring, velocity burst, new high-risk country, unusual amount); the labels are kept for evaluation only. No real person or account is used.

## Results

Measured on a second fake population the model never saw (seed 43, 600 customers, 22,863 payments), next to the same rules the backend runs. Full table: [`ml/reports/evaluation.md`](../ml/reports/evaluation.md), regenerated and checked by CI.

| At 0.99 | Patterns caught (of 60) | False holds per 1,000 ordinary payments |
|---|---|---|
| Rules alone | 38 | 14.6 |
| Model alone | 45 | 2.1 |
| Rules + model | 59 | 16.5 |

The model adds the two patterns the rules are blind to: **slow structuring** (just-under-limit payments spread over hours, 11 of 12) and **one huge payment at night** (12 of 12). That is 21 more catches for 1.9 more false holds per 1,000, inside the budget of 5, so it is **on by default** (AC-US-19.2).

Why 0.99 and not stricter: at 0.995 it catches only 5 of 12 slow structuring cases. Why 4,096 payments per tree and not the usual 256: with 256, a tree almost never sees a night-time payment, so the model could not tell night from day and missed every unusual night payment.

## Limits

- **Fake data.** The numbers show the method works on patterns we injected ourselves; a real bank's habits are messier. Retrain and re-measure before trusting it anywhere else.
- **Blind spot:** a first payment to a high-risk country looks ordinary to it (1 in 12 at best). The rules cover that.
- **New customers:** with fewer than 3 earlier payments `amountVsUsual` is 0, so a big first payment is judged only on its size.
- **Reasons are a guide, not a proof.** They name the features furthest from typical, not exactly what the forest used.
- **Fail closed:** if the service is down or slower than 50 ms, the payment is held. Integration tests, the browser tests and the Azure demo run without it (`ANOMALY_ENABLED=false`).

## Watching it (drift)

`GET /metrics` on the service gives the Population Stability Index (PSI) of each feature over the last 2,000 scored payments, compared with the training data, in the Prometheus format. Below 0.1: nothing changed. 0.1 to 0.25: watch. Above 0.25: habits have moved, retrain and run `python -m rased_ml.evaluate` again before shipping the new version.
