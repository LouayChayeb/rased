# Performance strategy

## Target

**SLO: p95 screening time < 200 ms at 100 payments/s**, measured with k6 and published (NFR-PERF-01). This is a recommended portfolio target; adjust it to what is measured honestly, and say so.

**p95** = 95% of requests are faster than this. **SLO** = service level objective, a promised number.

## Latency budget for one API payment (recommendation)

| Step | Budget |
|---|---|
| HTTP + auth (JWT validation, cached keys) | 10 ms |
| Validation + idempotency insert | 15 ms |
| Name normalisation (2 names) | 5 ms |
| Elasticsearch candidate search | 40 ms |
| Scoring candidates | 10 ms |
| Redis counters + rules | 10 ms |
| Anomaly service | 30 ms |
| Decision + audit append + outbox (one transaction) | 30 ms |
| Headroom | 50 ms |
| **Total p95** | **< 200 ms** |

Timeouts in [ERROR_HANDLING](ERROR_HANDLING.md) are set so a slow dependency becomes a fast Hold instead of a slow answer.

## Techniques

| Area | Technique |
|---|---|
| Candidate search | Elasticsearch does the broad fuzzy/phonetic search; Java scoring runs only on the top N candidates (recommendation N = 20) |
| Normalisation | ICU transliterator instance reused (thread-safe instances cached); precomputed normalised tokens for list aliases at index time |
| Behaviour rules | Redis sorted sets, one round trip using a pipeline or Lua script per payment |
| Anomaly model | Model loaded once at service start; features computed in Java, small JSON |
| Database | Connection pool sized to cores (HikariCP); indexes on all lookup columns; batched outbox relay |
| Audit append | Single transaction with the decision; advisory lock held as briefly as possible; measure contention at 100/s |
| Kafka | Batch consume; parallelism by partition (key = idempotency key) |
| Caching | Current list version ID cached in memory and refreshed on `ListVersionPublished`; JWKS keys cached |
| Statelessness | App instances hold no session state, so they can scale out (NFR-FLEX-03) |
| JVM | Java 21 virtual threads for blocking I/O (recommendation; measure first) |

## Not in the payment path
- AI assistant (on demand, seconds are acceptable).
- Case creation (asynchronous through events).
- List refresh and re-screening (background jobs, rate-limited so they don't hurt live screening).

## Load testing (k6)

| Scenario | Shape | Pass criterion |
|---|---|---|
| `steady` | 100 payments/s for 10 min, realistic name mix (90% clean, 10% near-matches) | p95 < 200 ms, error rate 0, fail-closed 0 |
| `spike` | 0 → 200/s in 30 s | No lost payments; recovers to SLO in 1 min |
| `es-down` | `steady` while Elasticsearch is stopped | 100% Hold, p95 still bounded by timeouts (TC-30) |
| `kafka` | 100 msg/s on `payments.incoming` | Consumer lag stays < 5 s |

Run on the self-hosted runner (laptop) to avoid using GitLab compute minutes. Publish the HTML/JSON summary in `docs/results.md`, including machine specs.

## Measurement honesty
- Report hardware (laptop CPU, RAM) next to the numbers.
- Warm up the JVM before measuring (1 min).
- Report p50, p95, p99 and throughput, not only the best run.
