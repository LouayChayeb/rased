# ADR-0003: Fail closed: no result means Hold

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** FR-SCR-05, NFR-SAFE-01

## Context
If Elasticsearch, Redis, the anomaly service or the list data is unavailable, the system can't fully screen a payment. Letting it pass unscreened is the worst possible failure for a bank: a sanctioned party could be paid.

## Decision
**No complete screening result means `Hold(SCREENING_UNAVAILABLE)`.** Timeouts, exceptions and open circuit breakers (code that stops calling a failing service for a while) all end in Hold, never Pass.

This applies to **all three checks**: sanctions matching, behaviour rules and the anomaly model. Applying it to the anomaly model too is a recommendation beyond the guides; it is the conservative reading of "if the check can't run, the payment is held". If the anomaly model is cut (ADR-0011), it simply isn't one of the checks.

The API answers `200` with `outcome: HOLD`, not a `5xx`, so a caller can't mistake an error for permission to proceed.

## Alternatives considered
| Option | Why not |
|---|---|
| Fail open (pass when unsure) | Unacceptable compliance risk |
| Return an error and let the caller decide | Callers may retry or pass; responsibility becomes unclear |
| Fail closed only for sanctions, open for behaviour checks | Simpler for operations, but inconsistent; can be reconsidered with a new ADR if anomaly-service outages hold too many payments |

## Consequences
- Innocent payments are delayed during outages. This is the accepted trade-off for compliance.
- Outages create held cases; analysts need a bulk "re-screen held-for-unavailability" action once services recover (recommendation).
- Operations must alert quickly on `SCREENING_UNAVAILABLE` rate.
- **Update (week 6):** candidate searches are remembered per name and list version (`CachingCandidateSearch`). A published version never changes, so a remembered answer is exactly what Elasticsearch would return. During an Elasticsearch outage, names already searched in the current version are still checked, from memory; only new names are held. Fail closed still holds: no payment passes without its names being checked.

## How we'll know it was right
Integration test stops Elasticsearch mid-run and asserts 100% Hold for names not yet searched, and a correct answer for a remembered one (TC-13); hands-on experiment during a k6 run (TC-30).
