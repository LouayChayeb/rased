# Tech stack

All tools are free and open source, or free tiers used without a card. Versions are pinned in the build files when the repo is created; check the current stable release of each on day 1 (recommendation: Java 21 LTS, current Spring Boot 3.x, current Angular LTS).

## Application

| Layer | Choice | What it is | Why |
|---|---|---|---|
| Language (backend) | **Java 21** | – | Records, sealed types, pattern matching; banking market standard |
| Framework | **Spring Boot** + **Spring Modulith** | Java framework / add-on that enforces modules inside one app | Modular monolith (ADR-0001) |
| Frontend | **Angular** (with built-in i18n) | Front-end framework | Required by job market; FR/EN UI |
| Anomaly model | **Python** (FastAPI, scikit-learn; recommendation) | – | Data-science ecosystem; isolated service (ADR-0011) |
| Name processing | **ICU4J** | Unicode library with Arabic-Latin transliteration | Ready-made transliteration |
| String similarity | Apache Commons Text (Jaro-Winkler) + phonetic (recommendation: Double Metaphone, plus Arabic-aware variant table) | – | Combined matchers |

## Data

| Choice | What it is | Used for |
|---|---|---|
| **PostgreSQL** + **pgvector** | Main database + extension for embeddings | Source of truth; RAG vectors |
| **Flyway** | Applies numbered SQL migration files | Schema changes |
| **Elasticsearch** (single node, 512 MB–1 GB heap) | Search engine with fuzzy and phonetic matching | Candidate name search |
| **Redis** | In-memory store | Counters, rate limits |
| **Kafka** (single node, KRaft) | Event log | Payment stream, decisions |

## AI

| Choice | Used for | Note |
|---|---|---|
| **Ollama** | Local chat model + local embedding model (main adapter) | Pin model names and digests; pick open models that fit 16 GB RAM (check at start) |
| **Gemini API free tier** | Optional cloud adapter | Never enable billing; check limits in Google AI Studio |
| **Ragas** | RAG evaluation (faithfulness, answer relevancy, context precision, context recall); judge model runs on Ollama | CI job |
| ~~Azure OpenAI~~ | Rejected | Uses credit; student access may be blocked (ADR-0004) |

## Security and identity

| Choice | Used for |
|---|---|
| **Keycloak** (local) / **Microsoft Entra ID** (Azure) | OpenID Connect login |
| **Azure Key Vault** | Secrets in the cloud demo |
| **Trivy** | Container and dependency vulnerability scan |
| **OWASP ZAP** | Dynamic web scan |
| **OWASP Dependency-Check** or Trivy fs (recommendation) | Library vulnerabilities |
| **CycloneDX** (recommendation) | SBOM (software bill of materials) |
| **gitleaks** (recommendation) | Secret scanning |

## Quality and testing

| Tool | Purpose |
|---|---|
| JUnit 5, AssertJ | Unit tests |
| jqwik | Property-based tests |
| ArchUnit, Spring Modulith test | Architecture rules |
| Testcontainers | Real PostgreSQL, Kafka, ES, Redis in tests |
| OpenAPI generator + contract tests | API compatibility |
| PIT | Mutation testing |
| Playwright | End-to-end browser tests |
| axe (via @axe-core/playwright) | Accessibility |
| k6 | Load testing |
| SonarQube Community Build | Quality gate |
| Spotless, Checkstyle | Java format and style |
| ESLint, Prettier | TypeScript lint and format |

## Operations

| Tool | Purpose |
|---|---|
| Docker / docker compose (Docker Desktop free for personal use, or Docker in WSL2) | Local run |
| OpenTelemetry (Java agent + Collector) | Traces and metrics |
| Prometheus, Grafana | Metrics store, dashboards, alerts |
| Terraform | Azure resources as code |
| GitLab.com Free + self-hosted runner | CI/CD |
| OBS Studio | Demo video |

## Resource budget on a 16 GB laptop (recommendation)

| Service | Memory cap |
|---|---|
| Elasticsearch | 1 GB heap (512 MB minimum) |
| Kafka (KRaft) | 512 MB |
| PostgreSQL | 512 MB |
| Redis | 128 MB |
| Keycloak | 768 MB |
| Spring Boot app | 1 GB |
| Anomaly service | 256 MB |
| Ollama + small model | 4–6 GB |
| Prometheus + Grafana + Collector | 512 MB |
| SonarQube (on demand only) | 2 GB |

Use docker compose **profiles** (`core`, `ai`, `obs`, `quality`) so not everything runs at once.
