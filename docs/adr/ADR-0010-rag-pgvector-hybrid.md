# ADR-0010: RAG on PostgreSQL + pgvector with hybrid search

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** FR-AST-01..07, NFR-AI-01, NFR-AI-02

## Context
**RAG** (retrieval-augmented generation): before the LLM answers, the code finds relevant documents and gives them to it, so it answers from those documents instead of memory. The assistant must cite sources, allow "I don't know", resist prompt injection, and be measured.

## Decision
- **Corpus:** FATF 40 Recommendations, the written screening policy, rule descriptions, and the alert's own evidence. Documents come only from a reviewed `corpus/` folder in Git with a checksum per version (LLM04 poisoning defence).
- **Chunk by section**; store text + embedding in PostgreSQL with **pgvector**.
- **Hybrid search:** keyword + vector, then **re-rank** the top results. Keyword search uses PostgreSQL full-text search (recommendation, to keep one store; Elasticsearch is an alternative).
- **Retrieval filtered by the user's permissions before ranking** (LLM08).
- **Prompt:** fixed instructions + chunks + payment fields inside a clearly marked DATA block that must never be followed (LLM01).
- **CitationGuard:** every claim needs a citation, else "I don't know" (LLM09).
- **No state-changing tools** (LLM06); output escaped before display (LLM05); per-user rate limit and token caps in Redis (LLM10).
- **Evaluation:** 50-question golden set scored with **Ragas** (faithfulness, answer relevancy, context precision, context recall) in CI; faithfulness ≥ 0.9; any drop blocks the change.

## Alternatives considered
| Option | Why not |
|---|---|
| Separate vector DB (e.g. Qdrant) | Another service on a 16 GB laptop; pgvector is enough |
| Vector-only search | Misses exact rule IDs and legal terms |
| Agent with tools | Excessive agency; humans decide |

## Consequences
- Re-ranking with a local model adds latency; acceptable for an on-demand explanation (not in the payment path).

## How we'll know it was right
TC-21..25; Ragas table per version in `docs/results.md`.

## Implementation notes (T-5.2)
- `corpus/` at the repository root holds the documents: screening policy, rule descriptions, FATF R.6/10/16/20 summary notes, and supervisor guidance (`access: SUPERVISOR`). Maven packs it into the jar.
- `corpus/CHECKSUMS.sha256` is the reviewed list. `CorpusIngestor` refuses any file that is not listed or whose SHA-256 differs, and keeps the reviewed version already loaded. `ReviewedCorpusTest` fails the build when a document changed without its checksum.
- `MarkdownChunker` makes one chunk per `##`/`###` section (long sections are cut at paragraph ends, about 1,500 characters). Headings start with a section ID (`4.2`, `R.16`, `STRUCTURING`), which is what citations name: `corpus/screening-policy.md#4.2`.
- Tables `rag_document` and `rag_chunk` (V15): `vector(768)` with an HNSW cosine index, and a generated `tsvector` with a GIN index for the keyword half of the search.
- Loading runs 20 s after start and every 10 minutes; unchanged documents (same checksum and embedding model) are skipped. If the embedding model is down, the run stops and the next one tries again.

## Implementation notes (T-5.3)
- `HybridRetriever`: the user's access scopes (`Viewer.scopes()`: analyst → `ALL`; supervisor → `ALL`, `SUPERVISOR`; admin → all three) go into the `WHERE` clause of both searches, so a chunk the user may not see is never a candidate (FR-AST-05, LLM08).
- Keyword half: PostgreSQL full text, any word may match, ranked by `ts_rank_cd`. Vector half: cosine distance on the HNSW index, only among chunks made with the current embedding model. 20 candidates each.
- Merge: reciprocal rank fusion (`1 / (60 + rank)` from each list), so the two score scales never need comparing.
- Re-rank: chunks containing an exact code or ID from the question (`STRUCTURING`, `SANCTIONS_MATCH`, `R.16`, `4.2`) get a bonus, most when it is their own section ID; at most 2 chunks per section. Rule-based rather than a cross-encoder model (KNOWN_LIMITATIONS).
- Embedding model down: the keyword half still answers and the result says vectors were not used.
