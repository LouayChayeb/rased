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
