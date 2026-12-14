# Scope and constraints

## In scope

- Payment intake through a REST API and a Kafka topic (transfers, wallet and card payments), with input fields modelled on **ISO 20022** (the international standard for bank payment messages: debtor, creditor, remittance information).
- Sanctions screening against the **OFAC SDN list** (US Treasury) and the **UN Security Council consolidated list**, downloaded daily and versioned.
- Name matching designed for Arabic names (transliteration, connector words like ben/bin/abd/al, word order).
- Behaviour monitoring: velocity, structuring, new high-risk country; an anomaly model.
- Decision engine (Pass | Hold) with evidence, versions, and fail-closed behaviour.
- Case management web app (Angular) with the four-eyes rule.
- RAG assistant that explains alerts and drafts suspicious-activity reports.
- Hash-chained audit log, verifier job and replay command.
- Login with OpenID Connect; roles analyst, supervisor, admin.
- French and English UI.
- Local run with `docker compose up`; Terraform for Azure (validated, deployment optional).
- Measured results: precision/recall, Ragas scores, load test.

## Out of scope

| Item | Why |
|---|---|
| PEP screening, adverse media, customer risk scoring | Real systems have them; too big for 6 weeks. Listed in KNOWN_LIMITATIONS. |
| Regulator report submission (for example goAML, the UN-built software many financial intelligence units use) | The assistant drafts a report; filing it is out of scope. |
| Real customer data | Legal and ethical reasons; fake data only. |
| EU sanctions list | Not in the guides (recommendation: possible later addition). |
| Microservices, Kubernetes (AKS), managed Kafka or Elasticsearch in the cloud | Cost and complexity; see ADR-0001 and ADR-0012. |
| Mobile app | Analysts work at a desk. |
| Paid AI APIs (including Azure OpenAI) | Zero-cost rule; see ADR-0004. |

## Constraints

### People and time

- **One developer**, learning as they go.
- **6 weeks + 2 days** of setup (Week 0). Each week must end shippable.
- If time runs short: cut features, never tests or docs. Cut the anomaly model first.
- The developer must understand every committed line, including lines written with AI help.

### Money: zero-cost rule

- Spend **€0**. Never add a card anywhere (Gemini billing, Azure pay-as-you-go, Oracle upgrade).
- Everything runs locally on a laptop with **16 GB RAM** and ~15 GB free disk.
- CI: GitLab.com Free (about 400 compute minutes/month) plus a self-hosted runner on the laptop for heavy jobs.
- AI: Ollama locally (open chat and embedding models); Gemini API free tier as the optional cloud adapter, billing never enabled.
- Live demo: only with Azure for Students credit ($100, no card), budget alert at $5, `terraform destroy` after recording. Otherwise, demo video + local run.
- Never buy a domain or leave cloud resources running.

### Technical

- Spring Boot modular monolith with seven modules; no microservices.
- Database changes only through Flyway migrations.
- Money as `BigDecimal`, never `double`.
- Timestamps stored in UTC.
- Memory caps: Elasticsearch heap 512 MB–1 GB; single-node Kafka in KRaft mode (no ZooKeeper).

### Data and legal

- Fake customer data only; account numbers masked.
- Check each sanctions source's URL and terms of use before automating. Read the OpenSanctions licence before using it.
- Respect personal-data principles of Tunisia's INPDP (national personal-data protection authority) and the EU GDPR as design guidance.

## Assumptions

| ID | Assumption | If wrong |
|---|---|---|
| A1 | OFAC and UN lists remain publicly downloadable in XML/CSV | Adjust the downloader; document in an ADR |
| A2 | A 16 GB laptop can run the full stack with the memory caps above | Run heavy services on demand only (compose profiles) |
| A3 | An open model running in Ollama is good enough for faithfulness ≥ 0.9 | Try a larger open model or the Gemini free tier; record results |
| A4 | Azure for Students is available through a school email | Use the no-cloud alternative (video + local run) |
