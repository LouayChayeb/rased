# Load test (k6)

`payments.js` sends realistic payments to `POST /api/v1/payments` with the payment channel's
client credentials (US-27, TC-38, TC-30). One scenario per run, picked with `SCENARIO`:

| Scenario | Traffic | Gate |
|---|---|---|
| `steady` | 1 min warm-up at 50/s, then 100/s for 5 min | p95 < 200 ms, < 1 % errors, no 5xx (NFR-PERF-01), < 1 % held as unavailable, < 5 % list hits |
| `spike` | 20/s, 300/s for 1 min, back to 20/s | < 1 % errors, no 5xx |
| `kafka-down` | 100/s for 2 min with Kafka stopped | p95 < 200 ms (decisions wait in the outbox) |
| `es-down` | 50/s for 2 min, only new names, Elasticsearch stopped `ES_STOP_AT` s in | every payment from 10 s after the stop is held as `SCREENING_UNAVAILABLE`, no 5xx (fail closed) |

After the outages the workflow also checks recovery: the outbox drains once Kafka is back, payments are screened again once Elasticsearch is back (no restart), and at the end every accepted payment has exactly one decision and every decision reached Kafka.

`load/demo.sh` runs a fifth, ungated scenario, `demo`: 2 payments a second, one in ten paying a listed name, as background traffic for the demo video.

Only the measured part (`phase:measured`) counts: the warm-up lets the JVM and caches settle.

**List hits** is the share of screened payments (not held as unavailable) held as
`SANCTIONS_MATCH`. The load names are ordinary Tunisian names and companies, so this is the
false-alarm rate against the real lists: a high number means the matching is too loose for real
traffic, even when the labelled set looks fine.

## In CI

The `load` workflow (Actions → load → Run workflow) starts the whole stack on one runner, loads the
real OFAC and UN lists, runs the four scenarios one after the other and puts the table on the run
page. Latest recorded numbers: [docs/results.md](../docs/results.md#load-test-us-27-tc-38-tc-30).

## On your machine

With the stack and the backend running (README, "Run it"):

```bash
k6 run -e SCENARIO=steady \
  -e TOKEN_URL=http://localhost:8180/realms/rased/protocol/openid-connect/token \
  -e CLIENT_SECRET="$RASED_CHANNEL_SECRET" \
  load/payments.js
```

`BASE_URL` (default `http://localhost:8080`) points at another port. The summary goes to
`load/out/<scenario>.json` and `.md` (git-ignored). A laptop running every container and k6 at once
is slower than a server; say which machine a number came from.
