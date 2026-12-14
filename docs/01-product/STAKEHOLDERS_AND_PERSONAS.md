# Stakeholders and personas

## Stakeholders

| Stakeholder | Interest | What they look at |
|---|---|---|
| **Louay (builder and owner)** | A portfolio project that proves bank-grade skills | Everything |
| **Recruiters** | A quick signal in 30 seconds | README pitch, demo video, results table |
| **Interviewers / tech leads** | Can this person explain design choices and quality? | ADRs, code, tests, architecture diagrams |
| **Bank compliance teams (simulated users)** | Fewer false alerts, clear evidence | Case screens |
| **Regulators (simulated)** | Reproducible, explained decisions | Audit log, replay output |

## Personas (simulated users of the system)

### Amira, compliance analyst

- Works at a Tunisian payment company; works in French; reads Arabic names daily.
- **Goal:** clear innocent alerts fast and never miss a real one.
- **Pain:** 400 alerts with no explanation; Arabic names shown garbled or reversed.
- **Needs from Rased:** ranked alerts, the evidence table, the name in its original script next to the Latin form, keyboard shortcuts, review in ≤ 3 clicks, an AI explanation with sources, a drafted report she can edit.
- **Role:** `analyst`.

### Karim, compliance supervisor (recommendation: name chosen for the documents)

- Approves risky decisions made by analysts (the four-eyes rule).
- **Goal:** see what he is approving, with evidence, and never approve his own work.
- **Needs:** a queue of decisions waiting for approval; the original maker's comment.
- **Role:** `supervisor`.

### Sami, platform administrator (recommendation)

- Runs the system: list refreshes, list versions, rule and model versions, audit verification.
- **Needs:** list versions admin screen, audit verifier report, dashboards.
- **Role:** `admin`.

### The central bank inspector (external, read-only, via the bank)

- Asks: "On 3 March you blocked customer X. Show me exactly why, and which version of the list you used."
- **Needs:** the replay output and the audit chain for that decision. Does not log in; an admin runs the replay and hands over the result.

### Payment channel (system actor)

- The bank's payment system that sends payments to Rased through the API or Kafka and reads back Pass/Hold.
- **Needs:** a documented API (OpenAPI), idempotent behaviour, fast answers.

## Roles and permissions summary

| Action | analyst | supervisor | admin |
|---|:-:|:-:|:-:|
| View alerts and cases | ✓ | ✓ | – |
| Clear / escalate (as maker) | ✓ | ✓ | – |
| Approve a risky decision (as checker, never own) | – | ✓ | – |
| Use AI assistant on a case | ✓ | ✓ | – |
| Refresh lists, view list versions | – | – | ✓ |
| Run audit verifier, replay | – | – | ✓ |

Admins don't see case content by default (recommendation: separation of duties). Details in [SECURITY_DESIGN](../04-engineering/SECURITY_DESIGN.md).
