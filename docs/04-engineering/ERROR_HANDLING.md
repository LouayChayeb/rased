# Error handling

## Principles

1. **Fail closed in the payment path.** Any failure while screening ends in `Hold(SCREENING_UNAVAILABLE)`, never `Pass` ([ADR-0003](../adr/ADR-0003-fail-closed.md)).
2. **Fail loudly everywhere else.** Errors are visible in logs, metrics and alerts; nothing is swallowed.
3. **One error format.** All HTTP errors use RFC 9457 problem details (recommendation).
4. **No personal data in errors.** Error messages and logs contain IDs, never names or account numbers.
5. **Retries only where safe.** Retries are safe because every write is idempotent (idempotency key, unique constraints, event IDs).

## Where failures can happen and what happens

| Failure | Detected by | Behaviour | Requirement |
|---|---|---|---|
| Invalid payment input | `PaymentValidator` | `400` problem details; nothing screened | FR-INT-04 |
| Duplicate idempotency key, same body | Unique constraint | Return stored decision (`200`) | FR-INT-03 |
| Duplicate key, different body | Body hash mismatch | `409 idempotency-key-reused` | FR-INT-03 |
| Elasticsearch slow/down | Timeout (recommendation 100 ms) / circuit breaker | `Hold(SCREENING_UNAVAILABLE)` | FR-SCR-05 |
| Redis down | Timeout / circuit breaker | `Hold(SCREENING_UNAVAILABLE)` | FR-SCR-05 |
| Anomaly service down | Timeout (50 ms) / circuit breaker | `Hold(SCREENING_UNAVAILABLE)` | FR-SCR-05 |
| No current list version | Startup check / `ListsApi` | `Hold(SCREENING_UNAVAILABLE)`; readiness probe fails | FR-SCR-05 |
| Unexpected exception in screening | Catch-all in `ScreeningService` | `Hold(SCREENING_UNAVAILABLE)` + error log + metric | FR-SCR-05 |
| PostgreSQL down | Connection error | `503` (no decision can be stored, so none is given; the channel must not release the payment without a decision) | NFR-REL-01 |
| Malformed Kafka message | Deserialiser | Send to `payments.incoming.dlq` with error code | FR-INT-02 |
| Kafka publish fails | Outbox relay | Row stays unpublished; relay retries with backoff; queue-lag alert | NFR-REL-01 |
| List download fails | `ListDownloader` | Keep previous version; alert; retry next run | FR-LST-01 |
| List parse fails | Parser | No new version; raw file kept for investigation; alert | FR-LST-02 |
| Four-eyes violation | `Approval.decide` | `403 four-eyes-violation` | FR-CAS-04 |
| Invalid case transition | `Case` aggregate | `409 invalid-transition` | FR-CAS-03 |
| LLM down / slow | Timeout (recommendation 30 s) | `503 assistant-unavailable`; case work continues without it | FR-AST-* |
| Assistant rate limit | Redis token bucket | `429` with `Retry-After` | FR-AST-06 |
| Answer without citations | `CitationGuard` | Replace with "I don't know" | FR-AST-03 |
| Audit chain broken | `ChainVerifier` | Critical alert naming the first broken entry | FR-AUD-02 |
| Replay differs | `ReplayService` | Report differences; log a warning event | FR-AUD-03 |

Note on PostgreSQL down: returning `503` is not "fail open". The payment is not released by Rased; the channel's contract (documented in the OpenAPI file) is *no decision = do not release*. This is stated explicitly in the API description.

## Resilience settings (recommendation; tune with the load test)

Implemented with **Resilience4j** (a Java library for timeouts, retries and circuit breakers).

Built so far (US-11): `ResilientCandidateSearch` wraps the Elasticsearch candidate search with the timeout (`rased.screening.search-timeout`, 100 ms) and a count-based circuit breaker (100 calls, 50%, open 2 s, then 10 trial calls; it was 20 calls and 10 s until the load test showed it held about 50 payments for every real timeout). Any failure, timeout or open circuit becomes `Hold(SCREENING_UNAVAILABLE)` in `ScreeningService`. The breaker's state and calls are exported as `resilience4j_circuitbreaker_*` metrics. Redis and the anomaly service get the same wrapper when they join the payment path (week 4, AC-US-11.2).

| Dependency | Timeout | Circuit breaker | Retry |
|---|---|---|---|
| Elasticsearch | 100 ms | open after 50% failures in 100 calls, 2 s wait | none (in payment path) |
| Redis | 20 ms | same | none |
| Anomaly service | 50 ms | same | none |
| LLM | 30 s | open after 5 failures, 60 s | 1 retry |
| List sources | 60 s | – | 3 retries, exponential backoff |
| Kafka outbox relay | – | – | infinite with backoff, max 30 s |

The total budget must keep p95 < 200 ms. No retries inside the payment path: a retry there costs latency and the fallback is already safe (Hold).

## Error catalogue (problem `type` values)

| Type | Status | Meaning |
|---|---|---|
| `/problems/validation` | 400 | Field errors listed in `errors[]` |
| `/problems/comment-required` | 400 | Case action without a comment (FR-CAS-04) |
| `/problems/unauthenticated` | 401 | Missing/invalid token |
| `/problems/forbidden` | 403 | Role not allowed |
| `/problems/four-eyes-violation` | 403 | Approver equals maker |
| `/problems/not-found` | 404 | Unknown ID |
| `/problems/idempotency-key-reused` | 409 | Same key, different body |
| `/problems/invalid-transition` | 409 | Action not allowed in current status, or approval already decided |
| `/problems/concurrent-change` | 409 | Someone else changed the case first (optimistic lock); reload and retry |
| `/problems/rate-limited` | 429 | Too many requests |
| `/problems/assistant-unavailable` | 503 | LLM unavailable |
| `/problems/service-unavailable` | 503 | Database unavailable |

## Front-end
- A global HTTP interceptor shows a translated message per problem `type`.
- `403 four-eyes-violation` shows: "You made this decision; another supervisor must approve it."
- Never display raw server stack traces.

## Testing errors
- Every row in the failure table has at least one test (unit or Testcontainers). The fail-closed rows are integration tests that stop the real container (TC-13, TC-30).
