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

## How it is wired

```
backend ──OTLP──► OpenTelemetry Collector ──► Prometheus ──► Grafana (dashboard, alerts)
                                └──────────► Jaeger (traces) ◄── Grafana "Traces" link
anomaly /metrics ───────────────────────────► Prometheus
```

- **Traces and metrics** leave the backend over OTLP through Spring Boot's own OpenTelemetry support (`spring-boot-starter-opentelemetry`, Micrometer). This replaces the Java agent first planned: same OTLP output, no extra jar or `-javaagent` flag to keep in step with the app. HTTP, Kafka, Redis and outgoing REST calls get spans; the trace id is in every log line.
- The backend opens **no metrics endpoint**: it pushes to the collector, so nothing new is exposed on the API port.
- Run it: `docker compose --profile core --profile obs up -d`, set `OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:4318` and `OTEL_METRICS_EXPORT_ENABLED=true` in `.env`, start the backend. Grafana opens on the dashboard **Rased · Screening and operations** (http://localhost:3000, read-only, no login); traces are in Jaeger (http://localhost:16686).
- Config: `infra/observability/` (collector, Prometheus, alert rules and their tests, Grafana datasources and dashboard JSON). Edit the JSON there, not in the Grafana UI.

## Metrics

Names as Prometheus shows them (Micrometer `rased.cases.review` → `rased_cases_review_seconds`).

### Technical
| Metric | Type | Source |
|---|---|---|
| `http_server_requests_seconds` | histogram, bucket edge at 200 ms | Spring MVC |
| `resilience4j_circuitbreaker_state` | gauge | Elasticsearch breaker |
| `rased_outbox_pending` | gauge: decisions not yet on Kafka | `OutboxRelay` |
| `rased_outbox_oldest_age_seconds` | gauge: how long the oldest of them has waited | `OutboxRelay` |
| JVM memory, GC, DB pool | standard | Micrometer |

### Business
| Metric | Meaning | Dashboard panel |
|---|---|---|
| `rased_screening_decisions_total{outcome}` | Pass/Hold counts | Payments / s, Pass and hold, Alerts per hour, Alert rate |
| `rased_screening_holds_total{reason}` | Holds by reason (a payment held for two reasons counts in both) | Holds by reason, Held as unavailable (fail closed) |
| `rased_cases_review_seconds{result}` | Time from the hold to the analyst's decision (cleared, escalated or sent for approval) | Review time |
| `rased_cases_open`, `rased_cases_open_oldest_age_seconds` | Cases waiting, and the oldest one's age | Queue, Oldest open case |
| `rased_cases_opened_total`, `rased_cases_actions_total`, `rased_cases_approvals_total` | Case flow | – |
| `rased_monitoring_rule_hits_total{rule}`, `rased_monitoring_anomaly_score` | Behaviour rules and anomaly model | – |
| `rased_audit_chain_valid` | 1 or 0 from the nightly verifier | Audit chain |
| `rased_anomaly_feature_psi{feature}` | Drift of each anomaly model input (PSI, anomaly service `/metrics`) | – |

## Dashboard (Grafana)

One dashboard, **Rased · Screening and operations** (`infra/observability/grafana/dashboards/rased-overview.json`):

1. **Screening:** payments per second, p95 latency against the 200 ms SLO line, share held as unavailable, alerts firing, audit chain, decisions waiting for Kafka; latency p50/p95/p99 and Pass/Hold over time.
2. **Compliance operations:** alerts per hour, alert rate, review time, oldest open case; holds by reason, queue size, Kafka lag.

A screenshot goes into the README.

## Alerts (SLO = p95 < 200 ms at 100 payments/s)

Rules in `infra/observability/alerts.yml`, evaluated by Prometheus, shown in Grafana's "Alerts firing" panel. `alerts-test.yml` proves each one with `promtool test rules` in CI (AC-US-27.3).

| Alert | Condition | Severity |
|---|---|---|
| `RasedSloAtRisk` | p95 of `POST /api/v1/payments` > 200 ms for 5 min | Warning |
| `RasedFailClosedSpike` | > 1 % of payments held as `SCREENING_UNAVAILABLE` for 2 min | Critical |
| `RasedOutboxLag` | oldest unpublished decision older than 60 s for 1 min | Warning |
| `RasedAuditChainBroken` | `rased_audit_chain_valid == 0` | Critical |

Not built yet (no metric for them): lists stale (> 36 h), model drift for a day. Sending alerts out (email, Discord webhook) needs Alertmanager or a Grafana contact point; on a laptop the dashboard is the only place they show.

## Health checks
- Spring Boot Actuator `/actuator/health/liveness` and `/readiness`. Readiness fails when there is no current list version or the database is unreachable.
- Actuator endpoints are not exposed publicly except health.
