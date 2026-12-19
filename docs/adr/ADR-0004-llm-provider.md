# ADR-0004: LLM provider: local Ollama first, Gemini free tier as cloud adapter

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** FR-AST-01..07, NFR-AI-01, NFR-COST-01

## Context
The assistant needs a chat model and an embedding model. The project must cost nothing. The quality guide considered Azure OpenAI through Azure for Students, but a March 2026 Microsoft Q&A thread reports that student subscriptions can be blocked from creating Azure OpenAI or Foundry resources without a support request, and Azure OpenAI consumes the limited credit. The zero-cost checklist (newer) therefore drops it.

## Decision
- Put the LLM behind **one interface, `Assistant`**, with two adapters:
  - **Main: Ollama** running an open chat model and an open embedding model locally (offline, free). It is also the Ragas judge.
  - **Cloud: Gemini API free tier**, with billing never enabled. Current limits are checked in Google AI Studio.
- Pin model names and digests; record the model version in every assistant interaction and in evaluation results.
- A config switch (`rased.assistant.provider=ollama|gemini`) chooses the adapter.
- Day 1: still check Azure AI access (as both guides say), but only to document the result; the design does not depend on it.

## Alternatives considered
| Option | Why not |
|---|---|
| Azure OpenAI | Uses credit; student access may be blocked |
| Paid OpenAI / Anthropic APIs | Cost |
| Only a cloud model | Demo breaks without internet or quota |

## Consequences
- Local models are smaller: faithfulness ≥ 0.9 may need prompt and retrieval work, or a larger open model. Results are published honestly per model.
- Only needed, masked fields are sent to any model (LLM02). With Gemini, data leaves the laptop: fake data only, which the project already requires.
- Changing the model is a change like any other: the RAG evaluation must not drop.

## How we'll know it was right
The demo runs fully offline; RAG evaluation passes in CI on the Ollama adapter (TC-21).

## Implementation notes (T-5.1)
- Port `com.rased.assistant.port.Assistant` (`complete(Prompt) → Completion`) and `Embedder` (`embed(text) → vector`). Adapters in `assistant/adapter/out`: `OllamaAssistant`, `OllamaEmbedder`, `GeminiAssistant`, `GeminiEmbedder`.
- `ASSISTANT_PROVIDER=ollama|gemini` picks the main chat model. `ASSISTANT_FALLBACK` (default `gemini`) is asked only when the main one can't answer, and only if `GEMINI_API_KEY` is set. The answer's model version says which one answered.
- Embeddings have no fallback (`ASSISTANT_EMBEDDING_PROVIDER`, default `ollama`): vectors from two models can't be compared, so each stored vector keeps its model version.
- Defaults: `llama3.1:8b` (changed from `llama3.2:3b` in T-5.7: the 3B model scored faithfulness 0.82 to 0.88 on the golden set, the 8B model 0.925; see `docs/results.md`) and `nomic-embed-text` (768 numbers) on Ollama; `gemini-2.5-flash` and `gemini-embedding-001` (cut to 768) on Gemini. The model version is `ollama:<name>@<12 characters of the digest>`. `OLLAMA_CHAT_DIGEST` pins the build: a different build under the same name is refused.
- Ollama runs in Compose with `--profile ai` (not in `core`: the models take a few GB).
