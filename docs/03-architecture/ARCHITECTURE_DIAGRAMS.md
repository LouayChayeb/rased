# Architecture diagrams

Diagrams follow the **C4 model**, a simple way to draw architecture at four zoom levels: context, containers, components, code. They are written in Mermaid so they live in Git next to the code.

## Level 1: System context

Who uses Rased and what it talks to.

```mermaid
flowchart TB
  analyst([Amira<br/>Compliance analyst])
  supervisor([Karim<br/>Supervisor])
  admin([Sami<br/>Admin])
  channel[[Bank payment channel<br/>API or Kafka]]
  rased[(<b>Rased</b><br/>Real-time payment screening)]
  ofac[[OFAC Sanctions List Service<br/>SDN list]]
  un[[UN Security Council<br/>consolidated list]]
  idp[[Identity provider<br/>Keycloak / Entra ID]]
  llm[[LLM<br/>Ollama local / Gemini free tier]]

  channel -->|payments| rased
  rased -->|Pass / Hold| channel
  analyst -->|reviews alerts| rased
  supervisor -->|approves risky decisions| rased
  admin -->|lists, audit, replay| rased
  rased -->|daily download| ofac
  rased -->|daily download| un
  rased -->|login| idp
  rased -->|explain, draft| llm
```

## Level 2: Containers

A *container* in C4 means a separately running thing (an app, a database), not only a Docker container.

```mermaid
flowchart TB
  subgraph Browser
    ui[Angular SPA<br/>case screens, FR/EN]
  end
  subgraph runtime["Rased runtime"]
    app[Spring Boot modular monolith<br/>intake, lists, screening, monitoring,<br/>cases, assistant, audit]
    ml[Anomaly service<br/>Python, FastAPI]
    pg[(PostgreSQL + pgvector<br/>data, audit, outbox, embeddings)]
    es[(Elasticsearch<br/>list entries, candidate search)]
    rd[(Redis<br/>counters, rate limits)]
    kf[[Kafka KRaft<br/>payments.incoming, screening.decisions]]
    ol[Ollama<br/>chat + embedding models]
    kc[Keycloak<br/>OIDC]
    otel[OpenTelemetry Collector]
    prom[(Prometheus)]
    graf[Grafana]
  end
  ui -->|HTTPS JSON| app
  ui -->|login| kc
  app -->|JDBC| pg
  app -->|REST| es
  app -->|RESP| rd
  app <-->|produce/consume| kf
  app -->|HTTP| ml
  app -->|HTTP| ol
  app -->|JWT validation| kc
  app -->|OTLP| otel --> prom --> graf
```

## Level 3: Components inside the Spring Boot app

```mermaid
flowchart LR
  subgraph intake
    PC[PaymentController]
    PK[PaymentKafkaListener]
    IS[IntakeService]
    IR[(PaymentRepository)]
  end
  subgraph lists
    LD[ListDownloader]
    LP[OfacParser / UnParser]
    LV[ListVersionService]
    LI[ListIndexer]
  end
  subgraph screening
    NN[NameNormalizer]
    CS[CandidateSearch port]
    MS[MatchScorer]
    DE[DecisionEngine]
  end
  subgraph monitoring
    RE[RuleEngine]
    CT[CounterStore port]
    AC[AnomalyClient port]
  end
  subgraph cases
    CSV[CaseService]
    FE[Approval four-eyes]
    CC[CaseController]
  end
  subgraph assistant
    AS[Assistant port]
    RT[HybridRetriever]
    GR[CitationGuard]
  end
  subgraph audit
    AL[AuditLog]
    VF[ChainVerifier]
    RP[ReplayCommand]
  end
  PC & PK --> IS --> DE
  DE --> NN --> CS
  CS --> MS --> DE
  DE --> RE
  RE --> CT
  RE --> AC
  DE -. event .-> CSV
  DE --> AL
  CSV --> FE
  CC --> CSV
  CSV --> AL
  AS --> RT --> GR
  LD --> LP --> LV --> LI
  RP --> DE
```

## Decision state machine

```mermaid
stateDiagram-v2
  [*] --> Received
  Received --> Screening
  Screening --> Pass: no hits and all checks ran
  Screening --> Hold: any hit
  Screening --> Hold: a check failed (fail closed)
  Pass --> [*]
  Hold --> CaseOpen
```

## Case state machine

```mermaid
stateDiagram-v2
  [*] --> OPEN
  OPEN --> IN_REVIEW: analyst opens
  IN_REVIEW --> CLEARED: clear (not risky)
  IN_REVIEW --> PENDING_APPROVAL: clear (risky) or escalate
  PENDING_APPROVAL --> CLEARED: supervisor approves clear
  PENDING_APPROVAL --> ESCALATED: supervisor approves escalation
  PENDING_APPROVAL --> IN_REVIEW: supervisor rejects
  ESCALATED --> REPORT_DRAFTED: analyst saves report draft
  CLEARED --> [*]
  REPORT_DRAFTED --> [*]
```

## Sanctions list refresh

```mermaid
sequenceDiagram
  participant S as Scheduler
  participant L as lists
  participant SRC as OFAC / UN
  participant PG as PostgreSQL
  participant ES as Elasticsearch
  participant C as cases
  S->>L: refresh()
  L->>SRC: download file
  L->>L: SHA-256 checksum
  alt same as latest
    L-->>S: no change
  else new
    L->>PG: insert list_version (immutable) + entries
    L->>ES: index entries under version v
    L->>PG: set current version = v
    L--)C: ListVersionPublished(v, added names)
    C->>C: re-screen known counterparties
  end
```

## RAG pipeline

```mermaid
flowchart LR
  Q[Analyst question<br/>+ case id] --> F[Permission filter]
  F --> K[Keyword search<br/>PostgreSQL full-text]
  F --> V[Vector search<br/>pgvector]
  K & V --> M[Merge + re-rank]
  M --> P[Prompt: instructions +<br/>chunks + payment fields in DATA block]
  P --> LLM[Assistant port<br/>Ollama / Gemini]
  LLM --> G{Every claim cited?}
  G -->|yes| A[Answer with citations]
  G -->|no| N["I don't know"]
  A & N --> LOG[(audit: prompt, sources,<br/>model version, answer)]
```

## Deployment: local

```mermaid
flowchart TB
  subgraph local["Laptop 16 GB, Docker Desktop or WSL2"]
    direction LR
    app[rased-app] --- pg[(postgres+pgvector)]
    app --- es[(elasticsearch 512MB-1GB heap)]
    app --- kf[[kafka KRaft single node]]
    app --- rd[(redis)]
    app --- ml[anomaly-svc]
    app --- ol[ollama]
    ui[angular via nginx] --- app
    kc[keycloak]
    obs[otel + prometheus + grafana]
    sq[sonarqube community, on demand]
    runner[GitLab runner, heavy jobs]
  end
```

## Deployment: optional Azure demo

```mermaid
flowchart TB
  subgraph azure["Azure for Students subscription"]
    rg[Resource group rased-demo]
    aca[Container Apps environment<br/>app, ui, kafka, es, redis, ml, ollama or Gemini]
    pgf[(Azure Database for PostgreSQL<br/>small tier)]
    kv[Key Vault]
    entra[Entra ID app registration]
    budget[Budget alert at $5]
  end
  rg --> aca & pgf & kv & budget
  aca --> pgf
  aca --> kv
  aca --> entra
```

No AKS, no managed Kafka, no managed Elasticsearch. Destroyed with `terraform destroy` after the demo is recorded.
