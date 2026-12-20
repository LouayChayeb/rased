# ADR-0009: Hash-chained audit log and replay

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** FR-AUD-01..04, NFR-REL-02

## Context
Someone could edit a past decision in the database and nobody would notice. A regulator asks for exact reproduction of a decision months later.

## Decision
- **Append-only `audit_entry` table** with a **hash chain**: `hash = SHA-256(prev_hash ‖ canonical form of the entry)` (exact format in DATA_MODEL, "Audit chain: what is hashed"). Each entry holds who, what, when (UTC), list/rule/model versions and evidence (with pseudonymous party IDs, ADR-0005).
- The app's database role has `INSERT` and `SELECT` only; a trigger refuses `UPDATE`/`DELETE`.
- Appends are serialised (PostgreSQL advisory lock, recommendation) to keep one chain.
- A **nightly verifier** (and on-demand endpoint) recomputes the chain and names the first broken entry.
- **Replay:** screening is a pure function of (payment, list version, rule version, model version). `rased replay --decision=<id>` reloads those inputs and compares results.
- Optional hardening (recommendation): publish the latest hash daily somewhere outside the database (e.g. a Git tag) so even a full-chain rewrite is detectable.

## Alternatives considered
| Option | Why not |
|---|---|
| Normal audit table | Silent edits undetectable |
| Blockchain / external ledger | Over-engineering for the goal |
| Event sourcing everything | Large redesign for limited gain |

## Consequences
- The lock limits audit write throughput; must be measured under the 100 payments/s load test.
- Replay needs old list indices, rule files and model files kept available (retention).

## How we'll know it was right
TC-26, TC-32 (edit a row → verifier names it); TC-28, TC-35 (replay identical).
