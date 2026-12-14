# ADR-0006: Sanctions sources (OFAC + UN) and list versioning

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** FR-LST-01..05, FR-SCR-04, NFR-REL-02

## Context
Made-up lists make the project look like a toy. Unversioned lists make past decisions impossible to explain: the inspector asks "which version of the list did you use on 3 March?".

## Decision
- Use two **real, public** sources: the **OFAC SDN list** (US Treasury, from the OFAC Sanctions List Service, XML/CSV) and the **UN Security Council consolidated list** (XML).
- Download **daily** (and on demand). Compute **SHA-256**; an unchanged file creates no new version.
- Each download is an **immutable list version** (raw file kept, entries parsed, Elasticsearch index per version, then an alias switch).
- Every decision stores the list version it used.
- When a version adds names, **re-screen** known counterparties (FR-LST-04).
- Before automating, check each source's current URL and terms of use (they change). **OpenSanctions** (which merges many lists) is not used unless its licence is read and fits (recommendation: not needed for the MVP).

## Alternatives considered
| Option | Why not |
|---|---|
| Synthetic lists | Not credible |
| OpenSanctions only | Licence terms must be checked; two official sources are enough |
| Overwrite the list in place | Breaks reproducibility |
| EU list too | Not in the guides; possible later addition |

## Consequences
- Storage grows with versions (small: lists are a few MB).
- Parsers must be tested against real sample files checked into the repo.

## How we'll know it was right
TC-01..04 pass; replay of an old decision uses the old version (TC-35).
