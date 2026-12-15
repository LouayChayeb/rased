# ml: fake data and the anomaly model

Python side of Rased (US-19, [ADR-0011](../docs/adr/ADR-0011-anomaly-model-service.md)). This folder holds the seeded fake-data generator (T-4.3). The anomaly service and its evaluation report arrive in T-4.4 and T-4.5.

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

## Tests

The generator uses only the Python standard library. The tests need pytest and ruff:

```bash
python3 -m venv .venv && .venv/bin/pip install -e '.[dev]'
.venv/bin/ruff format --check . && .venv/bin/ruff check . && .venv/bin/pytest
```
