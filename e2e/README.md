# Browser tests

Playwright drives a real browser through the main analyst flows, and axe checks each page for serious accessibility issues.

| Spec | Covers |
|---|---|
| `review-flow.spec.ts` | Escalate an alert in 3 clicks; a decision without a reason is refused (TC-27) |
| `four-eyes.spec.ts` | A supervisor cannot approve their own proposal; a second supervisor can (TC-37) |
| `case-detail.spec.ts` | Arabic name right-to-left next to its Latin form; French labels (TC-18) |
| `admin.spec.ts` | List versions and audit check for admins; refused for analysts (TC-04) |

## Run locally

The tests need Postgres, Redis, Keycloak, the backend on :8080, the English UI on :4200 and the French UI on :4201.

```bash
docker compose --profile core up -d postgres redis keycloak
(cd backend && ./mvnw spring-boot:run)          # with the env from .env
(cd ui && npm start)                            # English on :4200
(cd ui && npm run start:fr -- --port 4201)      # French on :4201
cd e2e && npm ci && npx playwright test
```

Demo users and the channel secret come from `RASED_DEMO_PASSWORD` and `RASED_CHANNEL_SECRET`, the same values Keycloak was started with. CI runs the same steps in `.github/workflows/e2e.yml`.
