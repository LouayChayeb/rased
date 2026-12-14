# Project overview

## In one sentence

Rased (رصد, "monitoring") is a real-time payment screening platform that checks every payment against sanctions lists and suspicious-behaviour rules **before** it goes through, holds the risky ones for a compliance analyst, and records every decision so it can be explained and replayed for a regulator.

## The analogy used throughout these documents

Think of an **airport security checkpoint**:

| Checkpoint | Rased |
|---|---|
| Passengers | Payments |
| Watchlist at the gate | Sanctions lists (UN, US OFAC) |
| X-ray machine | Screening rules and name matching |
| Officer who notices someone circling the gate | Behaviour monitoring (rules + anomaly model) |
| Search room | Case management |
| Officer's manual | AI assistant |
| Logbook the inspector reads afterwards | Audit log |

A good checkpoint is fast for normal passengers, never lets a listed person through, doesn't search every grandmother, and can explain every stop.

## What happens to one payment

```mermaid
flowchart LR
  A[Payment arrives<br/>API or Kafka] --> B[Idempotency key<br/>never processed twice]
  B --> C[Names normalised<br/>Arabic, titles, ben/bin]
  C --> D{Three checks}
  D --> D1[Sanctions match<br/>list version v]
  D --> D2[Behaviour rules]
  D --> D3[Anomaly model]
  D1 & D2 & D3 --> E{Decision}
  E -->|Pass| F[Payment continues]
  E -->|Hold| G[Case for analyst]
  G --> H[Clear or escalate<br/>four-eyes if risky]
  E --> I[(Hash-chained<br/>audit log)]
  H --> I
```

1. **It arrives** through a REST API or a Kafka stream and gets a unique idempotency key, so it can never be processed twice.
2. **Names are normalised**: "محمد بن علي", "Mohamed Ben Ali" and "BEN ALI, Muhammad" all become the same form.
3. **It is checked three ways**: against the real UN and OFAC sanctions lists (downloaded daily and versioned), against behaviour rules (for example 5 × 4,900 TND in one hour), and by an anomaly model.
4. **A decision is made: Pass or Hold**, always with the evidence (which name parts matched, the score) and the list, rule and model versions used. If a check cannot run, the payment is **held, never passed** ("fail closed").
5. **Held payments become cases** for an analyst, who clears or escalates them. A risky decision needs a second person (the "four-eyes" rule).
6. **Everything goes into a tamper-evident audit log**, and a `replay` command can reproduce any past decision exactly.

An **AI assistant** explains alerts in plain language with citations and drafts the suspicious-activity report. It can never change anything: a human always decides.

## The seven modules

| Module | Job | Checkpoint role |
|---|---|---|
| `intake` | Receives payments from the API and Kafka | Passengers arrive |
| `lists` | Downloads and versions the sanctions lists daily | The watchlist |
| `screening` | Name matching and rules, producing a decision with evidence | The X-ray |
| `monitoring` | Behaviour over time: velocity, structuring, anomaly model | Officer who notices circling |
| `cases` | Alerts, investigation, four-eyes approval | The search room |
| `assistant` | RAG: explains alerts and drafts reports; cannot change decisions | The officer's manual |
| `audit` | Append-only, tamper-evident log of every decision | The logbook |

## Why build it

- **Career fit.** In 228 banking and fintech job ads (LinkedIn, 10 Dec 2026), compliance appears in 41% of Tunisian and 65% of Gulf ads, payments in 18% and 59%. Rased sits where the two meet.
- **Skill gaps closed.** Azure (26% of Tunisian ads), data pipelines (23%), generative AI / RAG (21%), GitLab CI, Elasticsearch, Redis and Terraform. With Rased on the CV, keyword match rises from 88% to 96% (Tunisia) and from 86% to 93% (Gulf).
- **Measured, not claimed.** The project publishes numbers: screening precision and recall, RAG evaluation scores, and load-test latency.

## Stack at a glance

Java / Spring Boot (Spring Modulith), Angular, PostgreSQL + pgvector, Kafka, Elasticsearch, Redis, Python (anomaly model), Ollama (local LLM), Azure + Terraform, GitLab CI, Docker. Details: [TECH_STACK](../03-architecture/TECH_STACK.md).

## Success in one line

Correct decisions, explained, reproducible, safe, and cheap to change, proven with numbers in `docs/results.md`.

## Related documents

[PROBLEM_STATEMENT](PROBLEM_STATEMENT.md) · [PRODUCT_REQUIREMENTS](PRODUCT_REQUIREMENTS.md) · [SCOPE_AND_CONSTRAINTS](SCOPE_AND_CONSTRAINTS.md) · [STAKEHOLDERS_AND_PERSONAS](STAKEHOLDERS_AND_PERSONAS.md)
