# Demo video script (T-6.7, US-28)

Two minutes, recorded with OBS, linked from the README. The story: **one suspicious payment, from the moment it arrives to the analyst's decision, with the proof kept.** Every number on screen is real (the app or the CI runs), and the data is fake.

## Before recording

1. Stack up with the observability profile: `docker compose --profile core --profile obs up -d`, `.env` with `SPRING_PROFILES_ACTIVE=local`, `OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:4318`, `OTEL_METRICS_EXPORT_ENABLED=true`. Ollama running with `llama3.1:8b` and `nomic-embed-text` pulled (`--profile ai`).
2. Backend and UI running (README, "Run it locally"); lists downloaded (Sanctions Lists screen shows OFAC and UN with today's date).
3. Background traffic so the dashboards move: `load/demo.sh` (about 2 payments a second for 10 minutes, some with listed names). Start it 5 minutes before recording.
4. Ask the assistant one question on any case once, so the model is loaded and the take doesn't wait.
5. Browser: one window, 1920 × 1080, zoom 100 %, dark theme, bookmarks bar hidden. Tabs in order: Rased (signed in as `analyst1`), Grafana, a private window for `supervisor1`, the GitHub repo's Actions page.

**OBS:** Display or window capture of the browser, 1920 × 1080, 30 fps, MP4, microphone with noise suppression. Record each scene separately; cut them together and keep the whole thing under 2:00.

## Scenes

| # | Time | Screen | What to do | What to say |
|---|---|---|---|---|
| 1 | 0:00–0:12 | Dashboard | Let the counters tick for a second. | "Rased screens every payment against the OFAC and UN sanctions lists and the customer's usual behaviour, in under 200 milliseconds, and holds the suspicious ones for an analyst." |
| 2 | 0:12–0:27 | Alerts | Open Alerts, point at the newest high-risk hold, open it. | "This transfer was held: the creditor's name is close to a listed person. Rased doesn't decide alone; it opens a case." |
| 3 | 0:27–0:47 | Case Investigation | Show the match evidence (scores, birth year, nationality), then the money-flow graph. | "The analyst sees why: which list entry, how close the names are, what matched and what didn't, and who else this account paid." |
| 4 | 0:47–1:05 | Case → AI tab | Ask "Why was this payment held?" and let the answer appear with its sources. | "A local model explains the hold using only this case's facts and the bank's policy, with a source for every sentence. If it isn't sure, it says it doesn't know." |
| 5 | 1:05–1:20 | Case → Clear, then the supervisor window → Approvals | Clear with a short comment; in the supervisor window approve it. | "A high-risk decision needs a second person. The analyst can't approve their own action, four-eyes is enforced by the server." |
| 6 | 1:20–1:33 | Audit Trail | Show the new entries, press "Verify chain". | "Every decision and action goes into a hash-chained audit log. Change one row and the check fails. Any old decision can be replayed and gives the same result." |
| 7 | 1:33–1:48 | Grafana | The dashboard: p95 under the SLO line, alerts per hour, review time. | "Under load, 100 payments a second, p95 stays under 200 milliseconds. If a dependency fails, payments are held, never let through." |
| 8 | 1:48–2:00 | GitHub Actions page, then the README | Scroll the green workflows: ci, e2e, load, security, mutation, rag-eval. End on the README title. | "Every claim is checked in CI: accuracy, load, security scans, mutation tests and the assistant's answers. Rased, by Louay Chayeb." |

## Checks before publishing

- No real personal data on screen: only the seeded fake customers and public list entries.
- No secret on screen: `.env` closed, no terminal with tokens, Grafana and Keycloak admin pages not shown.
- The numbers said in scene 7 match `docs/results.md` (update the line if they changed).
- Upload as unlisted (YouTube) or into the GitHub release; put the link at the top of the README.
