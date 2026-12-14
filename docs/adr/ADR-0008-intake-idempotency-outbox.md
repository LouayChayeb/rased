# ADR-0008: Kafka + REST intake, idempotency key and outbox

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** FR-INT-01..04, NFR-REL-01

## Context
Payment channels retry. Networks fail between writing to the database and publishing an event. A retry must not screen a payment twice or create two cases; an event must never be lost.

## Decision
- Two entry points: **REST** (synchronous answer) and **Kafka** topic `payments.incoming` (stream). Both call the same `IntakeService`.
- **Idempotency key** per payment (header or Kafka message key), with `UNIQUE (idempotency_key)`; a repeated key returns the stored decision; same key + different body → `409`.
- `UNIQUE (payment_id, list_version_id)` on decisions.
- **Outbox pattern:** the decision and an `outbox_event` row are written in the **same database transaction**; a relay publishes outbox rows to Kafka and marks them published. Consumers are idempotent (at-least-once delivery).
- Kafka runs as a single node in **KRaft mode** (no ZooKeeper) locally.

## Alternatives considered
| Option | Why not |
|---|---|
| Publish to Kafka directly after commit | Event lost if the app crashes in between |
| Kafka transactions / exactly-once streams | More complex; outbox is simpler and explainable |
| REST only | Misses the "data pipelines" skill and stream use case |

## Consequences
- An outbox relay to run and monitor (queue lag metric).
- Consumers must dedupe by event ID.

## How we'll know it was right
TC-07 and TC-31 (5 sends → 1 decision); crash test: kill the app between commit and publish, restart, event is published once.
