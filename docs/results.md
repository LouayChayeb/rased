# Results

Measured numbers, updated whenever they change (Definition of Done). Each section says what was measured, on what data, and with which configuration, so every number can be reproduced.

## Name matching accuracy (US-12, TC-14)

**Status: week 6.** Scorer: `MatchScorer` (exact alias, token set, Jaro-Winkler, phonetic; US-09). Config: `thresholds-v3` (weights token-set 0.00, Jaro-Winkler 0.60, phonetic 0.40, partial-name penalty 0.35).

**Data:** 1,200 synthetic name pairs in `backend/src/test/resources/screening/labelled-pairs.csv` (600 true matches, 600 true non-matches), generated with a fixed seed from a table of common Tunisian, Maghreb and Gulf names (`LabelledSetGenerator`, `NameBank`). These numbers describe this test set, not real payment traffic. The pairs have names only, so the birth-year and nationality checks are not part of these numbers; they are covered by unit and property tests (TC-11).

**Reproduce:** `cd backend && ./mvnw test -Daccuracy` → `target/accuracy/summary.md` and `curve.csv`. CI runs it on every pull request and shows the table on the run page.

### How the weights were picked

Every combination of token-set weight 0 to 0.30 (steps of 0.05) and Jaro-Winkler/phonetic split 30/70 to 70/30 was tried, each at its best threshold with recall ≥ 98%. Precision only moved between 83.6% and 85.2%, so the choice matters little on this set. Token set at 0 was best: once phonetic and Jaro-Winkler are in, counting identical tokens adds nothing. It is still computed and stored as evidence for analysts.

### Chosen threshold: 0.66

0.68 is the highest threshold that meets the 98% recall gate, but only just (98.0%), so one more missed pair would fail the build. 0.66 keeps a margin.

**What it means in plain words:** out of 600 pairs that really are the same person, 590 are flagged and 10 are missed. Out of 694 flags, 104 are false alarms an analyst would clear.

**At 0.66: recall 98.3%, precision 85.0%** (TP 590, FP 104, FN 10, TN 496)

### Partial names (thresholds-v3, week 6)

The load test (T-6.1) ran ordinary payments against the real OFAC and UN lists, and almost every screened payment was held. The labelled set did not show this, because its pairs are full names. On the real lists, one shared word was enough for a hit: the payment name "bilal" scored 0.76 against the listed "Bilel Haddad", and a company called "Atlas" scored 0.66 against a listed "Atlas" company with more words.

thresholds-v3 lowers the score by 0.35 when two names share at most one word and at least one of them has more words (`MatchScorer.isPartial`). Words count as shared when they are close (Jaro-Winkler 0.80), have the same spelling key, or one contains the other ("bouzaid" and "zaid"). Company forms such as SARL or Ltd don't count. With the penalty, a partial name can never be a hit on its name alone (1 − 0.35 < 0.66). The adjustment is stored with the hit, so the analyst sees why the score is lower ("1 of 1 screened words and 1 of 2 listed words match"). When a listed entry has several aliases, the best alias is picked after the penalty, so a full alias beats a one-word one.

On the labelled set, recall went from 98.7% to 98.3% (2 more misses, both a dropped father's name) and precision from 83.7% to 85.0%. Two names of the same person usually share two words or more, also when the father's name is left out or the order changes.

| Threshold | Precision | Recall |
|---|---|---|
| 0.50 | 84.3% | 99.0% |
| 0.55 | 84.3% | 99.0% |
| 0.60 | 84.9% | 99.0% |
| 0.65 | 85.0% | 98.8% |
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
| arabic_vs_latin | 100 | 3 |
| different_person | 200 | 0 |
| father_and_son | 40 | 40 |
| father_dropped | 100 | 5 |
| same_family_name | 150 | 7 |
| same_given_name | 150 | 5 |
| similar_given_name | 60 | 52 |
| spelling_variant | 100 | 1 |
| swapped_order | 100 | 0 |
| title_added | 100 | 1 |
| typo | 100 | 0 |

### What the errors show

92 of the 104 false alarms come from two deliberately hard kinds of pair:

- **Father and son** (`Ali ben Mohamed X` vs `Mohamed ben Ali X`): always flagged, because the name is compared as an order-free set of tokens, so the two names are an exact alias (score 1). On a real payment the birth-year check (US-09) lowers that to 0.85 when the years differ, which is still a hit. That is on purpose: a perfect name match stays an alert even with a different birth year, because list birth dates are often wrong or missing. The lower score does rank the alert below a match whose birth year agrees. Telling father and son apart from word order is a later improvement, if real alerts show it is needed.
- **Similar given names** (Mohamed/Mahmoud, Hassan/Hussein, same family): 52 of 60 flagged. Their spelling keys collide by design; Jaro-Winkler pulls the score down but not below the threshold.
- **Missed matches** (10) are mostly glued or split forms: "Benammar" vs "Ben Ammar", "Noureddine" vs "Nour Eddine", or a dropped father's name.

### History

| Config | Scorer | Threshold | Recall | Precision |
|---|---|---|---|---|
| thresholds-v1 (week 1) | spelling keys + Jaro-Winkler, equal weights | 0.63 | 98.2% | 83.8% |
| thresholds-v2 (week 2) | four matchers, exact alias = 1, weights 0 / 0.60 / 0.40 | 0.66 | 98.7% | 83.7% |
| thresholds-v3 (week 6) | v2 + partial-name penalty 0.35 | 0.66 | 98.3% | 85.0% |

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

50 questions about 9 test cases (`eval/rag/golden-set.json`), answered by the real assistant and scored with Ragas 0.4 in the CI job `rag-eval`. Embeddings `nomic-embed-text`, judge `qwen2.5:7b`, all on Ollama on free GitHub runners (4 cores, no GPU). Measured 2026-12-19.

| Answer model and version | Faithfulness | Answer relevancy | Context precision | Context recall | Answered (of 47 answerable) | "I don't know" (of 3 unanswerable) |
|---|---|---|---|---|---|---|
| llama3.2:3b, first prompt (judged by itself) | 0.798 | 0.621 | 0.661 | 0.742 | 47 | 0 |
| llama3.2:3b, question repeated after DATA (judged by itself) | 0.823 | 0.745 | 0.671 | 0.626 | 41 | 3 |
| llama3.2:3b, same, judge qwen2.5:7b, two runs | 0.911 and 0.822 | 0.757 and 0.778 | 0.455 and 0.456 | 0.976 and 0.966 | 42 and 44 | 3 and 3 |
| llama3.2:3b, fixed seed and nonce, hold-reason guard | 0.876 / 0.825 | 0.784 / 0.720 | 0.440 / 0.446 | 0.976 / 0.966 | 41 / 44 | 3 / 3 |
| **Baseline: llama3.1:8b, same prompt and guard** | **0.925** | **0.722** | **0.456** | **1.000** | **42** | **3** |

- The bar is faithfulness ≥ 0.9, and no metric more than 0.03 below the baseline ([baseline run](https://github.com/LouayChayeb/rased/actions/runs/50493789463)).
- **Why the default model changed:** the 3B model never reached the bar reliably. Its typical error was a last sentence borrowed from another policy section ("it was also held for SCREENING_UNAVAILABLE"). The 8B model needs about 5 GB of RAM and about 48 seconds per answer on 4 CPU cores (25 seconds for the 3B model).
- **Runs were not repeatable at first:** with a random nonce in every prompt and no model seed, the same code scored 0.911 and then 0.822. Ollama now gets seed 42 and the golden-set run uses a fixed nonce.
- Expected corpus sections were retrieved for 97.7 percent of questions; the supervisor-only section never reached an analyst's prompt.
- **Context precision is low (0.456)** because each prompt carries every piece of case evidence plus four corpus sections, and most questions need one or two. That is by design (the model must see the whole case), so it is tracked for drops, not pushed up.
- **5 answerable questions got "I don't know"**: the safe failure when the question's wording and the source differ.
- The first two rows were judged by the same 3B model that wrote the answers; it marked plainly supported one-sentence answers as half unsupported, so they are not comparable with the rest.
