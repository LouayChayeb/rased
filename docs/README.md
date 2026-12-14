# Rased (رصد): documentation set

Rased ("monitoring" in Arabic) is a real-time payment screening platform for anti-money-laundering (AML). It checks every payment **before** it goes through and holds the suspicious ones for a human analyst.

These documents describe what Rased is, what it must do, how it is built, how quality is ensured, how it is delivered, and how the finished product is verified.

## Source of truth

Everything here is derived from two guides written earlier for this project:

- **best-practices.html**: the one-page checklist (rules, tools, zero-cost setup, 6-week plan).
- **quality-guide.html**: the long version (why each rule exists, ISO 25010 targets, OWASP LLM Top 10, interview answers).

Where the two guides differ, the newer **zero-cost** choices in best-practices win (for example: local Ollama as the main AI model, and an Azure deployment that is optional and only in week 6). Anything in these documents that goes beyond the guides is marked **(recommendation)**.

## How to read the set

| Folder | Question it answers | Start with |
|---|---|---|
| [01-product](01-product/) | What are we building, and why? | [PROJECT_OVERVIEW](01-product/PROJECT_OVERVIEW.md) |
| [02-requirements](02-requirements/) | What must the software do? | [FUNCTIONAL_REQUIREMENTS](02-requirements/FUNCTIONAL_REQUIREMENTS.md) |
| [03-architecture](03-architecture/) | How will it be built? | [SYSTEM_ARCHITECTURE](03-architecture/SYSTEM_ARCHITECTURE.md) |
| [04-engineering](04-engineering/) | How do we keep technical quality high? | [CODING_STANDARDS](04-engineering/CODING_STANDARDS.md) |
| [05-delivery](05-delivery/) | How will we develop and ship it? | [DEVELOPMENT_ROADMAP](05-delivery/DEVELOPMENT_ROADMAP.md) |
| [06-quality](06-quality/) | How do we verify the finished product? | [TEST_PLAN](06-quality/TEST_PLAN.md) |

## ID scheme (used across all documents)

| Prefix | Meaning | Defined in |
|---|---|---|
| `FR-<MODULE>-nn` | Functional requirement (INT intake, LST lists, SCR screening, MON monitoring, CAS cases, AST assistant, AUD audit, SEC security, UI) | FUNCTIONAL_REQUIREMENTS |
| `NFR-<AREA>-nn` | Non-functional requirement (quality target) | NON_FUNCTIONAL_REQUIREMENTS |
| `UC-nn` | Use case | USE_CASES |
| `US-nn` | User story | USER_STORIES |
| `AC-US-nn.x` | Acceptance criterion for a story | ACCEPTANCE_CRITERIA |
| `TC-nn` | Test case in the final test plan | TEST_PLAN |
| `R-nn` | Risk | RISK_REGISTER |
| `ADR-nnnn` | Architecture decision record | [adr](adr/) |
| `T-w.n` | Task (week w, task n) | TASK_BREAKDOWN |

The chain is always: **requirement → story → acceptance criteria → test → roadmap week**. If you change one link, update the others.

## Diagrams

Diagrams use [Mermaid](https://mermaid.js.org/), a text format that GitLab and GitHub render as pictures automatically.
