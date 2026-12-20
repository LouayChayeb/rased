# ADR-0007: Name matching: normalise, Elasticsearch candidates, combined scoring

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** FR-SCR-01..03, FR-SCR-06, NFR-FUN-01

## Context
Arabic leaves short vowels unwritten, so one Arabic name has several valid Latin spellings. Many Arabic names are chains (given name + father + grandfather) with no fixed surname. A single fuzzy threshold either floods analysts or misses true matches. A Federal Reserve paper (2025) reports OFAC's own search tool uses edit distance and Jaro-Winkler; other research notes such string-distance methods handle name variants poorly.

## Decision
1. **Normalise first:** NFKC → ICU Arabic-Latin transliteration → lowercase, strip accents and titles → mark connector tokens (ben/bin/ibn, abd/abdel/abdul, al/el) → order-free token set.
2. **Candidate search in Elasticsearch** (fuzzy + phonetic) against the decision's list version, to keep latency low.
3. **Combine matchers** into one score: exact alias, token-set, Jaro-Winkler per token, phonetic. Weights are tuned on the labelled set (recommendation: start equal-weighted, then fit).
4. **Secondary checks:** date of birth and nationality lower the score when they differ.
5. **Explainable:** store matched tokens and every matcher's score.
6. **Measured:** labelled set of ≥ 1,000 pairs; precision/recall curve in CI; threshold picked from the curve; build fails if recall < 98%.

## Alternatives considered
| Option | Why not |
|---|---|
| One fuzzy matcher with one threshold | Poor precision/recall trade-off |
| ML/embedding name matching | Harder to explain to an inspector; can be compared later |
| Commercial screening engine | Cost; nothing to show in interviews |

## Consequences
- Normaliser is the most-tested component (unit + property tests).
- Results describe the synthetic test set, not real traffic (stated next to the numbers).

## Update (week 6): partial names
The load test against the real OFAC and UN lists showed that one shared word ("bilal" against "Bilel Haddad") was enough for a hit, so almost every payment was held. thresholds-v3 adds a fifth step: a name that shares at most one word with a longer listed name loses 0.35, so it can't be a hit on its name alone. Recall on the labelled set went from 98.7% to 98.3%, precision from 83.7% to 85.0% (`docs/results.md`).

thresholds-v4 adds rare-word evidence: when every word two names share is common in the lists ("mohamed", "ali", "ibrahim", counted from the real OFAC and UN files in `screening/common-words.txt`) and the names differ elsewhere, the score loses 0.35. Names that match word for word keep their score. The labelled set gained 100 pairs of this kind; recall stays 98.3% and false alarms on the 1,300 pairs drop from 175 to 114 (`docs/results.md`). The word counts are a checked-in file, not computed from each list version, so a decision can be replayed with exactly the words it used; a new file needs a new thresholds version.

## How we'll know it was right
TC-09..11, TC-14; the precision/recall curve in `docs/results.md`.
