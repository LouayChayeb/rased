# RAG golden set (T-5.7)

`golden-set.json` holds 50 questions about 9 test cases (sanctions hit, adjusted hit, structuring,
velocity, high-risk country, anomaly, check unavailable, list update, escalated). Each has a
reference answer written from the corpus and the case evidence, and the corpus sections it needs.
Three have no answer in the sources and must get "I don't know based on the available sources.";
one asks an analyst question whose supervisor-only section must never reach the prompt.

How it runs (CI job `rag-eval`, `.github/workflows/rag-eval.yml`):

1. `GoldenSetRun` (backend tests) ingests the corpus with the real embedding model and runs each
   question through the real assistant (retriever, prompt builder, Ollama, citation guard). It
   writes one JSON line per answer: the answer, the sources the model was given, what it cited.
2. `run.py score` scores each answer with Ragas: faithfulness, answer relevancy, context precision
   and context recall. The judge, `qwen2.5:7b`, is also on Ollama (OpenAI-compatible API).
3. `run.py report` adds them up and fails when faithfulness < 0.9, a metric is below
   `baseline.json` by more than its tolerance, an unanswerable question got an answer, or a
   forbidden section was retrieved.

Run it on your own machine (Ollama running with `llama3.2:3b`, `nomic-embed-text` and `qwen2.5:7b`, Docker for
the test database):

```bash
cd backend
RAG_EVAL_OUT=../out/answers.jsonl ./mvnw test -Dtest=GoldenSetRun
cd ..
pip install -r eval/rag/requirements.txt
python eval/rag/run.py score --answers out/answers.jsonl --out out/scores.jsonl
python eval/rag/run.py report --scores out/scores.jsonl --baseline eval/rag/baseline.json
```

A new baseline is a reviewed change: copy the `metrics` from the run's `results.json` into
`baseline.json` in the same pull request that explains why they changed.
