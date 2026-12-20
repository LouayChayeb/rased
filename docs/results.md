# Results

Measured numbers, updated whenever they change (Definition of Done). Each section says what was measured, on what data, and with which configuration, so every number can be reproduced.

## Name matching accuracy (US-12, TC-14)

**Status: week 6.** Scorer: `MatchScorer` (exact alias, token set, Jaro-Winkler, phonetic; US-09). Config: `thresholds-v4` (weights token-set 0.00, Jaro-Winkler 0.60, phonetic 0.40, partial-name penalty 0.35, common-word penalty 0.35).

**Data:** 1,300 synthetic name pairs in `backend/src/test/resources/screening/labelled-pairs.csv` (600 true matches, 700 true non-matches), generated with a fixed seed from a table of common Tunisian, Maghreb and Gulf names (`LabelledSetGenerator`, `NameBank`). These numbers describe this test set, not real payment traffic. The pairs have names only, so the birth-year and nationality checks are not part of these numbers; they are covered by unit and property tests (TC-11).

**Reproduce:** `cd backend && ./mvnw test -Daccuracy` → `target/accuracy/summary.md` and `curve.csv`. CI runs it on every pull request and shows the table on the run page.

### How the weights were picked

Every combination of token-set weight 0 to 0.30 (steps of 0.05) and Jaro-Winkler/phonetic split 30/70 to 70/30 was tried, each at its best threshold with recall ≥ 98%. Precision only moved between 83.6% and 85.2%, so the choice matters little on this set. Token set at 0 was best: once phonetic and Jaro-Winkler are in, counting identical tokens adds nothing. It is still computed and stored as evidence for analysts.

### Chosen threshold: 0.66

0.68 is the highest threshold that meets the 98% recall gate, but only just (98.0%), so one more missed pair would fail the build. 0.66 keeps a margin.

**What it means in plain words:** out of 600 pairs that really are the same person, 590 are flagged and 10 are missed. Out of 704 flags, 114 are false alarms an analyst would clear.

**At 0.66: recall 98.3%, precision 83.8%** (TP 590, FP 114, FN 10, TN 586), on the 1,300-pair set. Precision is lower than v3's 85.0% only because the set gained 100 hard pairs (see "Common words" below): on those same 1,300 pairs, v3 has precision 77.1%.

### Partial names (thresholds-v3, week 6)

The load test (T-6.1) ran ordinary payments against the real OFAC and UN lists, and almost every screened payment was held. The labelled set did not show this, because its pairs are full names. On the real lists, one shared word was enough for a hit: the payment name "bilal" scored 0.76 against the listed "Bilel Haddad", and a company called "Atlas" scored 0.66 against a listed "Atlas" company with more words.

thresholds-v3 lowers the score by 0.35 when two names share at most one word and at least one of them has more words (`MatchScorer.isPartial`). Words count as shared when they are close (Jaro-Winkler 0.80), have the same spelling key, or one contains the other ("bouzaid" and "zaid"). Company forms such as SARL or Ltd don't count. With the penalty, a partial name can never be a hit on its name alone (1 − 0.35 < 0.66). The adjustment is stored with the hit, so the analyst sees why the score is lower ("1 of 1 screened words and 1 of 2 listed words match"). When a listed entry has several aliases, the best alias is picked after the penalty, so a full alias beats a one-word one.

On the labelled set, recall went from 98.7% to 98.3% (2 more misses, both a dropped father's name) and precision from 83.7% to 85.0%. Two names of the same person usually share two words or more, also when the father's name is left out or the order changes.

### Common words (thresholds-v4, week 6)

After v3, about 29% of the load test's ordinary payments were still held as list hits. Some of these names shared two words with a listed name, but only very common ones: "Ahmed Ben Ali" against the listed "Ahmed Ali Iman" (0.87). Counted over the 20,643 entries of the real OFAC and UN files, "ali" is in 425 entries, "muhammad" in 376 and "ahmed" in 201, while "trabelsi" is in fewer than 21. Two people who share only such words are most likely two different people.

thresholds-v4 lowers the score by 0.35 when every word two names share is common, and the names differ elsewhere (`MatchScorer.onlyCommonWordsShared`). Like the partial-name penalty, it means such a pair can't be a hit on its name alone. It never applies when the names match word for word, even if every word is common: "Omar Hammami" against the listed "Hammami Omar" is still a hit, and the birth year and nationality checks decide the rest. The two penalties don't add up; the larger one counts.

- **Which words are common:** `screening/common-words.txt` holds every word found in at least 0.1% of the list entries, with its count, made from the real files by `CommonWordsReport` (the file's header gives the download date and checksums). A word is common when it is in at least 80 entries (0.39%, 131 words), or when it is a close spelling of such a word (Jaro-Winkler 0.88): "Brahim" and "Ebrahim" are rare in the lists, but they are "Ibrahim".
- **Why not spelling keys:** they were tried first. "Hamdi" (a family name) has the key of "Ahmed", so a dropped father's name ("Ahmed bin Mustapha Hamdi" against "Ahmet Hamdi") was missed.
- **New pairs in the labelled set:** the set had no pair of this kind, so it could not show the problem. 100 non-matches were added (`common_names_only`: same common given and father's names, different family, for example "Mohamed Ben Ali Trabelsi" and "Muhammad bin Ali Gharbi"). They are appended after the old pairs, so the old 1,200 are unchanged. v3 flags 71 of the 100.

How the two settings were picked, on the 1,300 pairs (recall gate 98%):

| Common when in at least | Similarity 0.85 | Similarity 0.88 | Similarity 0.92 |
|---|---|---|---|
| (no rule, v3) | recall 98.3%, precision 77.1% | | |
| 150 entries (67 words) | 98.3%, 80.1% | 98.3%, 80.1% | 98.3%, 79.8% |
| 100 entries (105 words) | 97.7%, 83.2% | 98.3%, 82.6% | 98.3%, 82.4% |
| **80 entries (131 words)** | 97.7%, 83.7% | **98.3%, 83.8%** | 98.3%, 83.2% |
| 60 entries (176 words) | 97.5%, 83.7% | 98.2%, 83.8% | 98.2%, 83.2% |

Against the real lists the rule changes less than on the labelled set: of the 368 load-test names, 169 were close to a listed name with v3 and 168 with v4 (163 once weak aliases are no longer screened, see `load/README.md`). Most remaining hits are real fuzzy matches of short names, not common-word-only ones.

80 entries and 0.88 keep every true match that v3 found (the same 10 misses) and cut the false alarms from 175 to 114: 61 of the 71 new pairs, and none of the old ones change. A looser similarity or a lower cut-off starts to make family names common, which costs recall: at 0.85, three "Masri" pairs with a dropped father's name were missed.

### Curve (thresholds-v4, 1,300 pairs)

| Threshold | Precision | Recall |
|---|---|---|
| 0.50 | 83.0% | 99.0% |
| 0.55 | 83.0% | 99.0% |
| 0.60 | 83.5% | 99.0% |
| 0.65 | 83.8% | 98.8% |
| 0.70 | 84.7% | 97.2% |
| 0.75 | 85.0% | 94.5% |
| 0.80 | 84.8% | 87.2% |
| 0.85 | 84.7% | 77.3% |
| 0.90 | 81.5% | 58.2% |
| 0.95 | 88.9% | 46.7% |
| 1.00 | 93.8% | 10.2% |

### Errors at the chosen threshold, by kind of pair

| Kind | Pairs | Wrong |
|---|---|---|
| arabic_vs_latin | 100 | 3 |
| common_names_only | 100 | 10 |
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

92 of the 114 false alarms come from two deliberately hard kinds of pair:

- **Father and son** (`Ali ben Mohamed X` vs `Mohamed ben Ali X`): always flagged, because the name is compared as an order-free set of tokens, so the two names are an exact alias (score 1). On a real payment the birth-year check (US-09) lowers that to 0.85 when the years differ, which is still a hit. That is on purpose: a perfect name match stays an alert even with a different birth year, because list birth dates are often wrong or missing. The lower score does rank the alert below a match whose birth year agrees. Telling father and son apart from word order is a later improvement, if real alerts show it is needed.
- **Similar given names** (Mohamed/Mahmoud, Hassan/Hussein, same family): 52 of 60 flagged. Their spelling keys collide by design; Jaro-Winkler pulls the score down but not below the threshold.
- **Missed matches** (10) are mostly glued or split forms: "Benammar" vs "Ben Ammar", "Noureddine" vs "Nour Eddine", or a dropped father's name.

### History

| Config | Scorer | Threshold | Recall | Precision |
|---|---|---|---|---|
| thresholds-v1 (week 1) | spelling keys + Jaro-Winkler, equal weights | 0.63 | 98.2% | 83.8% |
| thresholds-v2 (week 2) | four matchers, exact alias = 1, weights 0 / 0.60 / 0.40 | 0.66 | 98.7% | 83.7% |
| thresholds-v3 (week 6) | v2 + partial-name penalty 0.35 | 0.66 | 98.3% | 85.0% |
| thresholds-v4 (week 6) | v3 + common-word penalty 0.35; 100 new hard pairs in the set | 0.66 | 98.3% | 83.8% (v3 on the same set: 77.1%) |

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

## Load test (US-27, TC-38, TC-30)

**Setup:** k6 2.4 and the whole stack (backend jar with production time limits, Postgres, Redis, Keycloak, Elasticsearch, Kafka, anomaly model) on one GitHub-hosted runner: 4 vCPU (AMD EPYC 7763), 15 GB RAM. Real OFAC and UN lists. Ordinary Tunisian names and companies, a quarter of them new names each time, so the name cache can't answer everything. **Reproduce:** the `load` workflow (Actions → load → Run workflow); the table is in the job log. Scenarios and gates: [`load/README.md`](../load/README.md).

### Last run (merge of #54)

| Run | Rate/s | p50 | p95 | p99 | Failed | 5xx | Held as unavailable | Gate |
|---|---|---|---|---|---|---|---|---|
| steady (100/s for 5 min) | 100 | 19 ms | **93 ms** | 148 ms | 0.15% | 0 | **0.06%** | pass |
| kafka-down (Kafka stopped) | 100 | 21 ms | 71 ms | 108 ms | 0% | 0 | 0.12% | pass |
| es-down (Elasticsearch stopped after 20 s) | 50 | 6 ms | 25 ms | 63 ms | 0% | 0 | 100% of new names | pass |
| spike (up to about 155/s) | 155 | 306 ms | 1,036 ms | 1,466 ms | 0% | 0 | 68% | pass (no errors) |

Recovery and consistency, checked in the database and on the Kafka topic after the runs: the outbox drained 0 s after Kafka came back, screening worked again 4 s after Elasticsearch came back, and of 81,743 accepted payments none was left without a decision, none had two, and none was missing from Kafka.

Run-to-run spread on shared runners is large: the run just before, with the same code, had steady p95 **38 ms** and 0.01% unavailable. Both are under the 200 ms target (NFR-PERF-01).

### How it got there

Each row is a load run on the same kind of runner, after the change named. Every change was kept only if the next run showed it helped.

| After | Steady p95 | Held as unavailable | What the run showed |
|---|---|---|---|
| first runs, then vectorised anomaly scoring (10 ms → 0.2 ms per score, same scores) | 265 to 772 ms | 32 to 99% | first the anomaly model (one Python worker) timed out; once it was fast, Elasticsearch calls queued behind a pool of 10 connections; the circuit breaker turned short slowdowns into long outages (641 real timeouts, 33,951 calls refused by the open breaker); Kafka-down failed and the outbox took about 5 minutes to drain |
| pool of 64, breaker window 100 and open 2 s, outbox in batches, name cache | 354 ms | 5.7% | Kafka-down passes, outbox drains in 0 s, 75% of searches answered from the cache. The flight recording: regular expressions about 20% of CPU, a shared transliterator lock with 80 ms waits |
| name normaliser without per-call regex or shared lock, ASCII fast path | **39 ms** | **0.00%** | next in line: a shared random-number lock behind `UUID.randomUUID()` (about 6,800 waits of 130 ms on average in 5 minutes), spelling keys about 15% of CPU |
| time-ordered ids from per-thread generators, remembered spelling keys | **38 ms** | 0.01% | backend CPU 45% → 30% of one core, Postgres 41% → 26%, Kafka 32% → 4%; lock waits 6,800 → 1,400 (most of the rest are inside Spring Modulith's event registry) |

### Limits

- **One machine:** k6 and the whole stack share 4 vCPUs, so these are numbers for a small single-node setup, not a cluster.
- **Spike:** above about 150/s Elasticsearch and the anomaly model miss their time limits, and payments are held as unavailable (fail closed) rather than slowed down or failed: no errors, no 5xx, but most are held. More capacity needs more machines, not more code tuning.
- **List hits are reported, not gated:** about 28% of the test's ordinary payments hit a list on name alone. 163 of its 368 short Tunisian names are close to a real listed name ("Omar Hammami" is listed). The matching fixes this run led to (partial names, common words, weak aliases) are in "Name matching accuracy" above; the reasoning is in `load/README.md`.

## Mutation testing (T-6.3)

**Tool:** PIT 1.31.0 with the JUnit 5 plugin, on the pure domain code (`com.rased.*.domain.*`), unit tests only. **Reproduce:** the nightly `mutation` workflow, or `cd backend && ./mvnw test-compile org.pitest:pitest-maven:mutationCoverage`. The build fails below 70%.

PIT makes small changes to the code (a `<` becomes `<=`, a `+` becomes `-`, a return value is replaced) and runs the tests again. A change the tests don't notice ("survived") is a line where the tests check less than they seem to.

| Mutants | Killed | Mutation score | Test strength |
|---|---|---|---|
| 553 | 471 | **85%** | 88% |

Test strength leaves out mutants that no test runs. The HTML report (workflow artifact) lists every surviving mutant by line.

## Security scans (T-6.4)

**Reproduce:** the `security` workflow (every PR that touches dependencies, Dockerfiles or the API, and weekly). No third-party actions: Trivy is downloaded with a checked SHA-256, ZAP runs from its official image.

| Scan | Target | Result |
|---|---|---|
| Trivy 0.77.0 (dependencies, secrets, misconfiguration) | repository, backend jar, anomaly image | **0 high or critical** after the fixes below |
| OWASP ZAP API scan | running backend, from `api/openapi.yaml`, with a channel token | 120 checks passed, **0 warnings, 0 high** |

The first scan found three things, all fixed: `lz4-java` and `snappy-java` (pulled in by the Kafka client) had known CVEs, so their fixed versions are pinned in `pom.xml`; and the anomaly image still carried `pip` with its own bundled libraries, which the service never uses at run time, so the image removes it. Each scan also writes a CycloneDX SBOM (list of every component).

## Backup and restore drill (T-6.5)

**Reproduce:** the monthly `restore` workflow, or `infra/postgres/backup.sh` and `infra/postgres/restore.sh <file> --yes`. Last run 2026-12-19.

The drill screens 20 payments (one to a listed name), takes a backup (5.8 MB with both lists), **deletes the database and its volume**, restores, and then checks:

| Check | Result |
|---|---|
| Rows in every table, before and after | identical |
| Audit chain (`java -jar rased.jar verify-audit`) | **valid**, 20 entries |
| Replay of the held decision (`replay --decision=<id>`) | **IDENTICAL** |
