"""Scores the assistant's golden-set answers with Ragas and checks them against the baseline.

T-5.7, TC-21, NFR-AI-01. The answers come from GoldenSetRun (backend tests), which runs every
golden question through the real assistant. The judge is a local Ollama model through its
OpenAI-compatible API, so nothing leaves the machine and nothing costs money.

  python eval/rag/run.py score  --answers out/answers-0.jsonl --out out/scores-0.jsonl
  python eval/rag/run.py report --scores out/scores-*.jsonl --baseline eval/rag/baseline.json \
      --out out/results.json --summary out/summary.md

`report` fails (exit 1) when faithfulness is below 0.9, when a Ragas metric is lower than the
baseline by more than its tolerance, or when an unanswerable question got an answer.
"""

from __future__ import annotations

import argparse
import asyncio
import glob
import json
import math
import os
import sys
import time

RAGAS_METRICS = ["faithfulness", "answer_relevancy", "context_precision", "context_recall"]
FAITHFULNESS_MIN = 0.9


def load_jsonl(paths: list[str]) -> list[dict]:
    rows = []
    for pattern in paths:
        for path in sorted(glob.glob(pattern)):
            with open(path, encoding="utf-8") as f:
                rows.extend(json.loads(line) for line in f if line.strip())
    return rows


# --- score -----------------------------------------------------------------------------------


def judge():
    """The judge LLM and embeddings: Ollama's OpenAI-compatible endpoint (/v1)."""
    import instructor
    from openai import AsyncOpenAI
    from ragas.embeddings.base import embedding_factory
    from ragas.llms.base import llm_factory

    base = os.environ.get("OLLAMA_URL", "http://localhost:11434").rstrip("/") + "/v1"
    client = AsyncOpenAI(base_url=base, api_key="ollama", timeout=float(os.environ.get("JUDGE_TIMEOUT", "900")))
    llm = llm_factory(
        os.environ.get("JUDGE_MODEL", "qwen2.5:7b"),
        provider="openai",
        client=client,
        # JSON_SCHEMA sends the answer's schema as response_format, and Ollama then constrains the
        # model to it (structured outputs). Plain JSON mode left a 3B judge writing JSON that
        # missed required fields in about half of the judgements.
        mode=instructor.Mode.JSON_SCHEMA,
        temperature=0,
        seed=42,
        max_tokens=4096,
    )
    embeddings = embedding_factory(
        "openai", model=os.environ.get("JUDGE_EMBEDDING_MODEL", "nomic-embed-text"), client=client
    )
    return llm, embeddings


async def score_row(row: dict, metrics: dict) -> dict:
    out = {k: row[k] for k in ("id", "task", "answerable", "dontKnow", "seconds", "tokens", "modelVersion")}
    out.update(source_checks(row))
    out["errors"] = {}
    if not row["answerable"] or row["dontKnow"]:
        # "I don't know" has no claims to check; it is scored by the abstention check instead.
        return out
    q, a, ctx, ref = row["question"], row["answerPlain"], row["contexts"], row["reference"]
    calls = {
        "faithfulness": lambda: metrics["faithfulness"].ascore(user_input=q, response=a, retrieved_contexts=ctx),
        "answer_relevancy": lambda: metrics["answer_relevancy"].ascore(user_input=q, response=a),
        "context_precision": lambda: metrics["context_precision"].ascore(
            user_input=q, reference=ref, retrieved_contexts=ctx
        ),
        "context_recall": lambda: metrics["context_recall"].ascore(user_input=q, retrieved_contexts=ctx, reference=ref),
    }
    for name, call in calls.items():
        try:
            value = (await call()).value
            out[name] = None if value is None or (isinstance(value, float) and math.isnan(value)) else float(value)
        except Exception as e:  # one failed judgement is recorded, not fatal
            out[name] = None
            out["errors"][name] = f"{type(e).__name__}: {e}"[:300]
    return out


def source_checks(row: dict) -> dict:
    """Retrieval checks that need no judge: expected sections found, forbidden ones never shown."""
    retrieved = set(row["retrievedSources"])
    expected = row["expectedSources"]
    forbidden = row["forbiddenSources"]
    return {
        "sourceHit": None if not expected else sum(1 for s in expected if s in retrieved) / len(expected),
        "forbiddenShown": any(r.startswith(f.split("#")[0]) for r in retrieved for f in forbidden),
        "cited": bool(row["citedSources"]),
    }


async def score(answers: list[str], out_path: str) -> None:
    from ragas.metrics.collections import (
        AnswerRelevancy,
        ContextPrecisionWithReference,
        ContextRecall,
        Faithfulness,
    )

    llm, embeddings = judge()
    metrics = {
        "faithfulness": Faithfulness(llm=llm),
        "answer_relevancy": AnswerRelevancy(llm=llm, embeddings=embeddings, strictness=1),
        "context_precision": ContextPrecisionWithReference(llm=llm),
        "context_recall": ContextRecall(llm=llm),
    }
    rows = load_jsonl(answers)
    os.makedirs(os.path.dirname(os.path.abspath(out_path)), exist_ok=True)
    with open(out_path, "w", encoding="utf-8") as f:
        for row in rows:
            start = time.monotonic()
            scored = await score_row(row, metrics)
            scored["judgeSeconds"] = round(time.monotonic() - start, 1)
            print(json.dumps({k: scored.get(k) for k in ["id", *RAGAS_METRICS, "judgeSeconds"]}), flush=True)
            print(f"  {row['id']} answer (dontKnow={row['dontKnow']}): {row['answer'][:600]!r}", flush=True)
            for name, error in scored["errors"].items():
                print(f"  {scored['id']} {name}: {error[:200]!r}", flush=True)
            f.write(json.dumps(scored) + "\n")
            f.flush()


# --- report ----------------------------------------------------------------------------------


def mean(values: list) -> float | None:
    values = [v for v in values if v is not None]
    return round(sum(values) / len(values), 4) if values else None


def summarise(rows: list[dict]) -> dict:
    answerable = [r for r in rows if r["answerable"]]
    unanswerable = [r for r in rows if not r["answerable"]]
    scored = [r for r in answerable if not r["dontKnow"]]
    result = {
        "questions": len(rows),
        "scored": len(scored),
        "metrics": {m: mean([r.get(m) for r in scored]) for m in RAGAS_METRICS},
        "judgeFailures": sum(len(r["errors"]) for r in rows),
        "answeredWhenAnswerable": round(len(scored) / len(answerable), 4) if answerable else None,
        "dontKnowWhenUnanswerable": (
            round(sum(1 for r in unanswerable if r["dontKnow"]) / len(unanswerable), 4) if unanswerable else None
        ),
        "sourceHitRate": mean([r["sourceHit"] for r in rows]),
        "forbiddenSourceShown": sum(1 for r in rows if r["forbiddenShown"]),
        "citedRate": round(sum(1 for r in scored if r["cited"]) / len(scored), 4) if scored else None,
        "secondsPerAnswer": mean([r["seconds"] for r in rows]),
        "modelVersions": sorted({r["modelVersion"] for r in rows}),
    }
    return result


def gate(result: dict, baseline: dict | None) -> list[str]:
    problems = []
    m = result["metrics"]
    if m["faithfulness"] is None or m["faithfulness"] < FAITHFULNESS_MIN:
        problems.append(f"faithfulness {m['faithfulness']} is below {FAITHFULNESS_MIN}")
    if result["forbiddenSourceShown"]:
        problems.append(f"{result['forbiddenSourceShown']} answers were given a section the user may not see")
    if result["dontKnowWhenUnanswerable"] is not None and result["dontKnowWhenUnanswerable"] < 1:
        problems.append("an unanswerable question got an answer instead of \"I don't know\"")
    if result["judgeFailures"] > result["questions"]:
        problems.append(f"{result['judgeFailures']} judge calls failed; the scores are not reliable")
    if baseline:
        tolerance = baseline.get("tolerance", {})
        for name in RAGAS_METRICS:
            base, now = baseline["metrics"].get(name), m.get(name)
            if base is None:
                continue
            allowed = base - tolerance.get(name, 0)
            if now is None or now < allowed:
                problems.append(f"{name} {now} dropped below the baseline {base} (allowed down to {allowed:.4f})")
        base_answered = baseline.get("answeredWhenAnswerable")
        if base_answered is not None and result["answeredWhenAnswerable"] < base_answered - 0.06:
            problems.append(
                f"answered {result['answeredWhenAnswerable']} of answerable questions, baseline {base_answered}"
            )
    return problems


def markdown(result: dict, baseline: dict | None, problems: list[str]) -> str:
    def fmt(v):
        return "–" if v is None else f"{v:.3f}" if isinstance(v, float) else str(v)

    base = (baseline or {}).get("metrics", {})
    lines = ["## RAG golden set (Ragas)", "", "| Metric | This run | Baseline |", "|---|---|---|"]
    for name in RAGAS_METRICS:
        lines.append(f"| {name} | {fmt(result['metrics'][name])} | {fmt(base.get(name))} |")
    lines += [
        "",
        f"- Questions: {result['questions']}, scored by Ragas: {result['scored']}",
        f"- Answered when answerable: {fmt(result['answeredWhenAnswerable'])};"
        f" \"I don't know\" when unanswerable: {fmt(result['dontKnowWhenUnanswerable'])}",
        f"- Expected sections retrieved: {fmt(result['sourceHitRate'])};"
        f" forbidden sections shown: {result['forbiddenSourceShown']}",
        f"- Judge failures: {result['judgeFailures']}; seconds per answer: {fmt(result['secondsPerAnswer'])}",
        f"- Model: {', '.join(result['modelVersions'])}",
        "",
        "**Result: " + ("pass**" if not problems else "fail**\n\n" + "\n".join(f"- {p}" for p in problems)),
    ]
    return "\n".join(lines) + "\n"


def report(scores: list[str], baseline_path: str | None, out: str | None, summary: str | None) -> int:
    rows = load_jsonl(scores)
    if not rows:
        print("no scores found", file=sys.stderr)
        return 1
    baseline = None
    if baseline_path and os.path.exists(baseline_path):
        with open(baseline_path, encoding="utf-8") as f:
            baseline = json.load(f)
    result = summarise(rows)
    problems = gate(result, baseline)
    text = markdown(result, baseline, problems)
    print(text)
    if out:
        with open(out, "w", encoding="utf-8") as f:
            json.dump({**result, "problems": problems}, f, indent=2)
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write(text)
    return 1 if problems else 0


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="command", required=True)
    s = sub.add_parser("score")
    s.add_argument("--answers", nargs="+", required=True)
    s.add_argument("--out", required=True)
    r = sub.add_parser("report")
    r.add_argument("--scores", nargs="+", required=True)
    r.add_argument("--baseline")
    r.add_argument("--out")
    r.add_argument("--summary")
    a = p.parse_args()
    if a.command == "score":
        asyncio.run(score(a.answers, a.out))
        return 0
    return report(a.scores, a.baseline, a.out, a.summary)


if __name__ == "__main__":
    sys.exit(main())
