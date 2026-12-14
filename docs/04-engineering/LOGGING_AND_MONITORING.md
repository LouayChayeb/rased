# Logging and monitoring

Goal: notice a problem **before** a user does, and trace any payment end to end, without ever logging personal data.

## Three signals

| Signal | Tool | Used for |
|---|---|---|
| **Logs** | SLF4J + Logback JSON → stdout (container logs) | Events and errors, IDs only |
| **Metrics** | Micrometer / OpenTelemetry → Prometheus → Grafana | Rates, latencies, business numbers |
| **Traces** | OpenTelemetry Java agent → Collector (→ Grafana Tempo or Jaeger, recommendation) | Follow one payment through intake → screening → cases |

**OpenTelemetry** is the open standard for collecting traces and metrics. **Prometheus** stores metrics. **Grafana** draws dashboards and sends alerts.

## Logging rules

- JSON format with fields: `timestamp` (UTC), `level`, `logger`, `message`, `correlationId`, `traceId`, `spanId`, `module`, and IDs (`paymentId`, `decisionId`, `caseId`).
- **Never log:** names, account numbers, remittance text, prompts or LLM answers. (Prompts and answers go to the **audit** log, which is access-controlled, not to app logs.)
- **Enforced by a test:** a log-scanning test runs the integration suite, collects logs and fails if an IBAN/account-number pattern or a seeded fake name appears (NFR-PRIV-01, TC-29). Today that is `AccountPrivacyIT`: it sends payments (one valid, one invalid) through the API, reads them back on every screen, and fails if the captured logs contain the numbers or any IBAN-shaped text.
- Levels: `ERROR` = needs action; `WARN` = degraded (e.g. fail-closed hold); `INFO` = business events (decision made, list version published); `DEBUG` off in demo.

## Audit log vs application log

| | Audit log | Application log |
|---|---|---|
| Purpose | Legal record of decisions and actions | Operations and debugging |
| Store | PostgreSQL `audit_entry`, hash-chained | stdout → container logs |
| Content | Who, what, when, versions, evidence (pseudonymous IDs) | IDs, technical details |
| Retention | Forever | 7–14 days (recommendation) |
| Editable | Never | Rotated |

## Metrics

### Technical
| Metric | Type |
|---|---|
| `rased_screening_duration_seconds` | histogram (p50/p95/p99) |
| `http_server_requests_seconds` | histogram |
| `rased_dependency_failures_total{dependency}` | counter |
| `resilience4j_circuitbreaker_state` | gauge |
| `kafka_consumer_lag` / outbox unpublished rows | gauge |
| JVM memory, GC, DB pool | standard |

### Business (from the guides)
| Metric | Meaning |
|---|---|
| `rased_decisions_total{outcome,reason}` | Pass/Hold counts by reason |
| Alerts per hour | Holds per hour |
| Alert rate | Holds / all payments |
| `rased_case_review_seconds` | Time from case open to decision |
| Queue lag | Oldest open case age; Kafka lag |
| `rased_fail_closed_total` | Holds with `SCREENING_UNAVAILABLE` |
| `rased_list_version_age_hours` | Hours since last successful list update |
| `rased_audit_chain_valid` | 1 or 0 from the verifier |
| `rased_assistant_tokens_total{user}` | Token use |
| `rased_anomaly_drift_psi` | Drift score of the anomaly model's inputs (PSI, recommendation) |

## Dashboards (Grafana)

1. **Screening overview:** throughput, p95 latency vs SLO line, Pass/Hold split, fail-closed count.
2. **Compliance operations:** alerts per hour, open cases, review time, approvals pending.
3. **Dependencies:** ES/Redis/anomaly/LLM latency, circuit breaker states, Kafka and outbox lag.
4. **Data freshness and integrity:** list version age, audit chain validity, model drift.

A screenshot of dashboard 1 goes into the README.

## Alerts (SLO = p95 < 200 ms at 100 payments/s)

| Alert | Condition (recommendation) | Severity |
|---|---|---|
| SLO at risk | p95 > 200 ms for 5 min, or error-budget burn rate high | Warning |
| Fail-closed spike | `rased_fail_closed_total` rate > 1% of payments for 2 min | Critical |
| Lists stale | list version age > 36 h | Warning |
| Audit chain broken | `rased_audit_chain_valid == 0` | Critical |
| Outbox lag | unpublished rows older than 60 s | Warning |
| Model drift | drift score above threshold for 1 day | Warning |

Alerts are sent to a Grafana contact point (email or a free Discord/Slack webhook, recommendation).

## Health checks
- Spring Boot Actuator `/actuator/health/liveness` and `/readiness`. Readiness fails when there is no current list version or the database is unreachable.
- Actuator endpoints are not exposed publicly except health.
