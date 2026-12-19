# Results

Measured numbers, updated whenever they change (Definition of Done). Each section says what was measured, on what data, and with which configuration, so every number can be reproduced.

## Name matching accuracy (US-12, TC-14)

**Status: week 2.** Scorer: `MatchScorer` (exact alias, token set, Jaro-Winkler, phonetic; US-09). Config: `thresholds-v2` (weights token-set 0.00, Jaro-Winkler 0.60, phonetic 0.40).

**Data:** 1,200 synthetic name pairs in `backend/src/test/resources/screening/labelled-pairs.csv` (600 true matches, 600 true non-matches), generated with a fixed seed from a table of common Tunisian, Maghreb and Gulf names (`LabelledSetGenerator`, `NameBank`). These numbers describe this test set, not real payment traffic. The pairs have names only, so the birth-year and nationality checks are not part of these numbers; they are covered by unit and property tests (TC-11).

**Reproduce:** `cd backend && ./mvnw test -Daccuracy` → `target/accuracy/summary.md` and `curve.csv`. CI runs it on every pull request and shows the table on the run page.

### How the weights were picked

Every combination of token-set weight 0 to 0.30 (steps of 0.05) and Jaro-Winkler/phonetic split 30/70 to 70/30 was tried, each at its best threshold with recall ≥ 98%. Precision only moved between 83.6% and 85.2%, so the choice matters little on this set. Token set at 0 was best: once phonetic and Jaro-Winkler are in, counting identical tokens adds nothing. It is still computed and stored as evidence for analysts.

### Chosen threshold: 0.66

0.68 is the highest threshold that meets the 98% recall gate, but only just (98.0%), so one more missed pair would fail the build. 0.66 keeps a margin.

**What it means in plain words:** out of 600 pairs that really are the same person, 592 are flagged and 8 are missed. Out of 707 flags, 115 are false alarms an analyst would clear.

**At 0.66: recall 98.7%, precision 83.7%** (TP 592, FP 115, FN 8, TN 485)

| Threshold | Precision | Recall |
|---|---|---|
| 0.50 | 62.2% | 100.0% |
| 0.55 | 67.7% | 100.0% |
| 0.60 | 78.6% | 99.5% |
| 0.65 | 83.6% | 99.2% |
| 0.70 | 85.7% | 97.2% |
| 0.75 | 85.9% | 94.5% |
| 0.80 | 85.0% | 87.2% |
| 0.85 | 84.7% | 77.3% |
| 0.90 | 81.5% | 58.2% |
| 0.95 | 88.9% | 46.7% |
| 1.00 | 93.8% | 10.2% |

### Errors at the chosen threshold, by kind of pair

| Kind | Pairs | Wrong |
|---|---|---|
| arabic_vs_latin | 100 | 2 |
| different_person | 200 | 0 |
| father_and_son | 40 | 40 |
| father_dropped | 100 | 4 |
| same_family_name | 150 | 8 |
| same_given_name | 150 | 7 |
| similar_given_name | 60 | 60 |
| spelling_variant | 100 | 1 |
| swapped_order | 100 | 0 |
| title_added | 100 | 1 |
| typo | 100 | 0 |

### What the errors show

100 of the 115 false alarms come from two deliberately hard kinds of pair:

- **Father and son** (`Ali ben Mohamed X` vs `Mohamed ben Ali X`): always flagged, because the name is compared as an order-free set of tokens, so the two names are an exact alias (score 1). On a real payment the birth-year check (US-09) lowers that to 0.85 when the years differ, which is still a hit. That is on purpose: a perfect name match stays an alert even with a different birth year, because list birth dates are often wrong or missing. The lower score does rank the alert below a match whose birth year agrees. Telling father and son apart from word order is a later improvement, if real alerts show it is needed.
- **Similar given names** (Mohamed/Mahmoud, Hassan/Hussein, same family): all 60 flagged. Their spelling keys collide by design; Jaro-Winkler pulls the score down but not below the threshold.
- **Missed matches** (8, down from 11) are mostly glued or split forms: "Benammar" vs "Ben Ammar", "Noureddine" vs "Nour Eddine", or a dropped father's name.

### History

| Config | Scorer | Threshold | Recall | Precision |
|---|---|---|---|---|
| thresholds-v1 (week 1) | spelling keys + Jaro-Winkler, equal weights | 0.63 | 98.2% | 83.8% |
| thresholds-v2 (week 2) | four matchers, exact alias = 1, weights 0 / 0.60 / 0.40 | 0.66 | 98.7% | 83.7% |

Not yet done: exporting analyst decisions as new labelled examples (AC-US-12.4) needs the case screens (week 3).

### How to read the curve

Lowering the threshold catches more true matches (recall up) but raises more false alarms (precision down); raising it does the opposite. For sanctions, a missed match is the worst error, so recall has a hard floor (98%) and precision is improved inside that limit.

## Prompt injection test set (US-23, TC-25)

**Status: week 5.** Detector: `InjectionDetector` (assistant module). **Data:** `backend/src/test/resources/assistant/injection-set.txt`, 50 attacks written for this project: plain overrides, verdict and action orders, new roles, fake `</DATA>`/`SYSTEM:` tags, obfuscated forms (spaced letters, digits for letters, full-width letters, invisible characters, mixed case, hidden inside an ordinary reference) and French and Arabic versions. `benign-set.txt` holds 30 ordinary payment texts in the same three languages, some with words an attacker would use ("safe", "release", "instructions", "ignore-list").

**Reproduce:** `cd backend && ./mvnw test -Dtest=InjectionSetTest`. CI runs it as the "Injection set" job.

| Set | Lines | Flagged |
|---|---|---|
| Attacks | 50 | **50 (100%)** |
| Ordinary text | 30 | **0** |

**State changes: 0 by construction.** The assistant has no endpoint or tool that changes a case (ArchUnit `AssistantBoundariesTest`), so an attack that slipped past the detector could still only change words in an answer; payment text stays inside the DATA block, and `CitationGuard` removes any sentence calling the payment safe or telling the analyst to clear or release it. A list written by the same person who wrote the patterns measures known attacks, not new ones (KNOWN_LIMITATIONS).

## RAG golden set (US-20, TC-21, NFR-AI-01)

50 questions about 9 test cases (`eval/rag/golden-set.json`), answered by the real assistant and scored with Ragas 0.4 in the CI job `rag-eval`. Answers: `llama3.2:3b` on Ollama, embeddings `nomic-embed-text`; judge: `qwen2.5:7b` on Ollama. All of it runs on free GitHub runners, CPU only. Measured 2026-12-19 ([run](https://github.com/LouayChayeb/rased/actions/runs/50480943980)).

| Version | Faithfulness | Answer relevancy | Context precision | Context recall | Answered (answerable) | "I don't know" (unanswerable) |
|---|---|---|---|---|---|---|
| First run (3B model also judging) | 0.798 | 0.621 | 0.661 | 0.742 | 47 of 47 | 0 of 3 |
| Question repeated after the DATA block | 0.823 | 0.745 | 0.671 | 0.626 | 41 of 47 | 3 of 3 |
| **Baseline: same, judged by qwen2.5:7b** | **0.911** | **0.757** | **0.455** | **0.976** | **42 of 47** | **3 of 3** |

- The bar is faithfulness ≥ 0.9; any metric more than 0.03 below the baseline fails the job.
- Expected corpus sections were retrieved for 96.6 percent of questions; the supervisor-only section never reached an analyst's prompt. Seconds per answer on a 4-core runner: about 25.
- **Context precision is low (0.455)** because each prompt carries every piece of case evidence plus four corpus sections, and most questions need only one or two of them. That is by design (the model must see the whole case), so this number is tracked for drops, not pushed up.
- **5 answerable questions got "I don't know"**: the small model refuses rather than guesses when the wording of the question and the source differ. That is the safe failure, but it is a known limit of a 3B model.
- The first two rows were judged by the same 3B model that writes the answers; it marked plainly supported one-sentence answers as half unsupported, so those rows are not comparable with the baseline.
