# ml: fake data and the anomaly model

Python side of Rased (US-19, [ADR-0011](../docs/adr/ADR-0011-anomaly-model-service.md)): the seeded fake-data generator (T-4.3) and the anomaly model service (T-4.4). The evaluation report against the rules comes with T-4.5.

## Fake, labelled payments

```bash
cd ml
python3 -m rased_ml.generate --seed 42 --out data/payments.csv --jsonl data/payments.jsonl
```

This makes 300 fake customers with ordinary habits over 30 days (about 11,000 payments), then gives a few of them one unusual pattern each. Every payment has a `scenario` label:

| Scenario | What it looks like | Caught by the rules (`rules-v1`)? |
|---|---|---|
| `normal` | The customer's usual payees, amounts and hours | – |
| `structuring` | 3 to 6 payments of 4,500 to 5,000 TND within an hour | Yes, `STRUCTURING` |
| `slow_structuring` | The same, but 40 to 90 minutes apart | No: outside the 60-minute window |
| `velocity_burst` | 12 to 18 small payments within 45 minutes | Yes, `VELOCITY` |
| `new_high_risk_country` | First payment to a payee in KP, IR or MM | Yes, `NEW_HIGH_RISK_COUNTRY` |
| `unusual_amount` | One payment 15 to 40 times the usual amount, at night, to a new payee | No |

The two scenarios the rules miss are on purpose: the anomaly model is only kept if it catches what the rules don't (AC-US-19.2).

- Same seed, same file, byte for byte. Change `--seed` for a different population.
- `data/payments.csv` is for the model. `data/payments.jsonl` holds `POST /api/v1/payments` bodies without the labels, each with an idempotency key, for seeding a running backend.
- Everything is invented. Names come from short tables of common names, and accounts are random digits. `data/` is gitignored.

## The anomaly model

An Isolation Forest learns what ordinary payments look like from the fake data, without using the labels. It scores each payment from 7 features, defined once in `rased_ml/features.py`; the backend computes the same ones from its Redis counters.

| Feature | Meaning |
|---|---|
| `logAmount` | Log of the amount |
| `amountVsUsual` | How far the amount is above the customer's usual amount (log scale; 0 with fewer than 3 earlier payments) |
| `isNight` | 1 between 00:00 and 05:00 UTC |
| `txCount1h`, `txCount24h` | The customer's payments in the last hour / day |
| `nearLimitCount6h` | Payments of 4,500 to 5,000 TND in the last 6 hours |
| `newCountry` | 1 for the first payment to that country |

The answer has three parts (AC-US-19.1):

- **Score**: 0 to 1. It is the share of training payments that look less unusual. 0.99 means "more unusual than 99% of what the model has seen".
- **Top reasons**: up to 3 features that are furthest above their typical value, with their share of the total.
- **Model version**: e.g. `anomaly-iforest-1.1.0+seed42`. It is stored with every decision.

```bash
python3 -m rased_ml.train                                  # data/payments.csv -> data/model.pkl
MODEL_PATH=data/model.pkl uvicorn rased_ml.service:app --port 8090
curl -s localhost:8090/score -H 'content-type: application/json' -d '{"features": {"logAmount": 9.3,
  "amountVsUsual": 3.4, "isNight": 1, "txCount1h": 1, "txCount24h": 1, "nearLimitCount6h": 0, "newCountry": 0}}'
```

In `docker compose` it is the `anomaly` service on port 8090. Its image trains the model while it is built, so the same commit always serves the same model. A call takes about 15 ms.

## Is the model worth it? (T-4.5)

`python3 -m rased_ml.evaluate` trains the model on one fake population and measures it on another one it never saw, next to a Python copy of the backend rules (`rased_ml/rules.py` reads the same `rules-v1.yaml`). It writes [`reports/evaluation.md`](reports/evaluation.md); CI fails if the committed report no longer matches the code.

The result: at a hold level of 0.99 the model catches slow structuring and huge night-time payments that the rules miss, for about 2 extra holds per 1,000 ordinary payments, so it is on by default (`ANOMALY_ENABLED=true`). Purpose, data, results and limits are in the [model card](../docs/MODEL_CARD.md).

## Drift

`GET /metrics` (Prometheus text format) gives, for each feature, the Population Stability Index (PSI) of the last 2,000 scored payments against the training data: below 0.1 nothing changed, 0.1 to 0.25 watch it, above 0.25 retrain. See `rased_ml/drift.py`.

```bash
curl -s localhost:8090/metrics | grep psi
```

## Tests

The generator uses only the standard library; the model needs numpy, scikit-learn and FastAPI (pinned in `pyproject.toml`).

```bash
python3 -m venv .venv && .venv/bin/pip install -e '.[dev]'
.venv/bin/ruff format --check . && .venv/bin/ruff check . && .venv/bin/pytest
```
