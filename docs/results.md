# Results

Measured numbers, updated whenever they change (Definition of Done). Each section says what was measured, on what data, and with which configuration, so every number can be reproduced.

## Name matching accuracy (US-12, TC-14)

**Status: first measurement, week 1.** Scorer: `NameMatchScorer` v1 (spelling keys + Jaro-Winkler, equal weights). Config: `thresholds-v1`.

**Data:** 1,200 synthetic name pairs in `backend/src/test/resources/screening/labelled-pairs.csv` (600 true matches, 600 true non-matches), generated with a fixed seed from a table of common Tunisian, Maghreb and Gulf names (`LabelledSetGenerator`, `NameBank`). These numbers describe this test set, not real payment traffic.

**Reproduce:** `cd backend && ./mvnw test -Daccuracy` → `target/accuracy/summary.md` and `curve.csv`. CI runs it on every pull request and shows the table on the run page.

### Chosen threshold: 0.63

The highest threshold whose recall stays at or above 98% is 0.64 (recall 98.0%). 0.63 was chosen to keep a small margin above the gate (recall 98.2%, precision 83.8%).

**What it means in plain words:** out of 600 pairs that really are the same person, 589 are flagged and 11 are missed. Out of 703 flags, 114 are false alarms an analyst would clear.

**At 0.63: recall 98.2%, precision 83.8%** (TP 589, FP 114, FN 11, TN 486)

| Threshold | Precision | Recall |
|---|---|---|
| 0.50 | 64.8% | 100.0% |
| 0.55 | 76.1% | 99.5% |
| 0.60 | 83.0% | 99.2% |
| 0.65 | 85.3% | 97.5% |
| 0.70 | 85.7% | 95.8% |
| 0.75 | 85.5% | 90.5% |
| 0.80 | 84.9% | 85.0% |
| 0.85 | 83.9% | 74.0% |
| 0.90 | 82.4% | 63.0% |
| 0.95 | 86.0% | 50.3% |
| 1.00 | 93.8% | 10.2% |

### Errors at the chosen threshold, by kind of pair

| Kind | Pairs | Wrong |
|---|---|---|
| arabic_vs_latin | 100 | 2 |
| different_person | 200 | 0 |
| father_and_son | 40 | 39 |
| father_dropped | 100 | 6 |
| same_family_name | 150 | 8 |
| same_given_name | 150 | 7 |
| similar_given_name | 60 | 60 |
| spelling_variant | 100 | 2 |
| swapped_order | 100 | 0 |
| title_added | 100 | 1 |
| typo | 100 | 0 |

### What the errors show

99 of the 114 false alarms come from two deliberately hard kinds of pair:

- **Father and son** (`Ali ben Mohamed X` vs `Mohamed ben Ali X`): almost always flagged, because the name is compared as an order-free set of tokens. Date of birth (week 2, US-09) is the planned way to separate them.
- **Similar given names** (Mohamed/Mahmoud, Hassan/Hussein, same family): all 60 flagged. Their spelling keys collide by design; Jaro-Winkler pulls the score down but not below 0.63.
- **Missed matches** are mostly glued or split forms: "Benammar" vs "Ben Ammar", "Noureddine" vs "Nour Eddine", "Bouzid" vs "Abu Zaid", or a dropped father's name. Candidates for the week 2 matchers (exact alias, phonetic).

Not yet done: exporting analyst decisions as new labelled examples (AC-US-12.4) needs the case screens (week 3).

### How to read the curve

Lowering the threshold catches more true matches (recall up) but raises more false alarms (precision down); raising it does the opposite. For sanctions, a missed match is the worst error, so recall has a hard floor (98%) and precision is improved inside that limit.
