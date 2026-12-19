# OWASP ASVS checklist (NFR-SEC-02)

Checked against **OWASP ASVS 5.0** (Application Security Verification Standard), Level 1 for the whole web app plus the Level 2 items SECURITY_DESIGN asks for: authentication, access control and logging. Requirements are summarised in plain words and grouped by ASVS chapter; the wording of the standard is the reference.

Status: **Met** (built and tested), **Partly** (built, with a gap stated), **Not met**, **N/A** (the feature does not exist in Rased). Reviewed 2026-12-19.

## V1 Encoding and sanitization

| Requirement | Status | How |
|---|---|---|
| Output is encoded for its context (HTML, JS, URL) | Met | Angular templates escape by default; no `innerHTML` with payment data |
| Database queries are parameterised | Met | `JdbcClient` with `?` parameters everywhere; no string-built SQL from input |
| No OS command or LDAP built from input | N/A | None exists |
| LLM prompts keep untrusted data apart from instructions | Met | DATA blocks with a per-request nonce; injection set in CI (TC-25) |

## V2 Validation and business logic

| Requirement | Status | How |
|---|---|---|
| Input validated against a positive schema | Met | `POST /api/v1/payments`: required fields, ISO country and currency, amount format, unknown fields refused (400) |
| Business flows can't be skipped or replayed | Met | Idempotency-Key per payment (same key + other body = 409); four-eyes for risky actions enforced by the server; optimistic version on cases |
| Limits on resource-heavy actions | Partly | Assistant: per-user limits in Redis (T-5.6). Payment intake has no rate limit: channels are trusted clients (KNOWN_LIMITATIONS) |

## V3 Web frontend security

| Requirement | Status | How |
|---|---|---|
| Anti-clickjacking and content-type headers | Met | Spring Security defaults on the API (`X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`); ZAP API scan clean |
| Content Security Policy on the UI | Not met | The Angular app is served by the dev server; a production server with a CSP is part of a real deployment |
| Cookies with Secure, HttpOnly, SameSite | N/A | The API sets no cookies (bearer tokens only) |
| HTTPS with HSTS | Partly | Local stack is plain HTTP on 127.0.0.1; the optional Azure demo uses HTTPS |

## V4 API and web service

| Requirement | Status | How |
|---|---|---|
| Correct HTTP methods and content types enforced | Met | Method-specific rules in `SecurityConfiguration`; JSON only |
| Errors don't leak internals | Met | RFC 9457 problem responses (`ProblemResponses`); no stack traces |
| API contract published and tested | Met | `api/openapi.yaml`; ZAP scans from it (`security.yml`) |

## V6 Authentication (Level 2)

| Requirement | Status | How |
|---|---|---|
| Authentication by a dedicated identity provider | Met | Keycloak (OIDC); the app stores no passwords |
| Brute-force protection | Met | Keycloak `bruteForceProtected: true` |
| No self-registration or password reset for staff | Met | Both off in the realm |
| Multi-factor authentication for privileged users | Not met | Not configured in the demo realm (Keycloak supports OTP) |
| Service-to-service authentication | Met | Payment channel uses client credentials with a secret from `.env` |

## V7 Session management

| Requirement | Status | How |
|---|---|---|
| No server session to steal | Met | Stateless API (`SessionCreationPolicy.STATELESS`), CSRF not applicable without cookies |
| Short-lived tokens, idle timeout | Met | Access token 5 minutes, SSO idle 30 minutes |
| Tokens not stored where other sites can read them | Met | `sessionStorage`, cleared when the tab closes |

## V8 Authorization (Level 2)

| Requirement | Status | How |
|---|---|---|
| Deny by default; every endpoint has a rule | Met | `anyRequest().denyAll()` after explicit rules; `SecurityRulesIT` checks every endpoint against every role |
| Least privilege by role | Met | channel / analyst / supervisor / admin; admin can't act on cases |
| Separation of duties | Met | A maker can never approve their own action (AC-US-15.2, server-side) |
| Database least privilege | Met | `rased_app` can read/write rows only; `rased_migrate` owns the schema; audit tables refuse UPDATE/DELETE even for the owner |

## V9 / V10 Tokens, OAuth and OIDC

| Requirement | Status | How |
|---|---|---|
| Token signature, issuer, expiry and audience checked | Met | Spring resource server with `issuer-uri` and `audiences: rased-api` |
| Authorization code flow with PKCE for the browser | Met | `rased-ui` public client, PKCE S256, no implicit flow, no password grant |

## V11 Cryptography

| Requirement | Status | How |
|---|---|---|
| Sensitive data encrypted with a vetted algorithm | Met | Account numbers: AES-256-GCM, random IV, bound to payment and party (`AccountCipher`) |
| Keys outside the code and the database | Met | `ACCOUNT_ENCRYPTION_KEY` from the environment; the app refuses to start without a valid one |
| Integrity of records | Met | Audit hash chain (SHA-256), nightly and on-demand verification, `verify-audit` command |

## V12 Secure communication

| Requirement | Status | How |
|---|---|---|
| TLS for all external connections | Partly | Official list downloads use HTTPS; Gemini (optional) uses HTTPS; local services talk plain HTTP on 127.0.0.1 or the Docker network |

## V13 Configuration

| Requirement | Status | How |
|---|---|---|
| No secrets in the repository | Met | `.env` git-ignored; gitleaks in CI; CI secrets generated per run |
| Dependencies free of known high/critical issues | Met | Trivy on dependencies, jar and image, 0 high/critical with a fix (`security.yml`); SBOM kept |
| Unneeded features and endpoints off | Met | Actuator exposes only `health` and `info`; metrics are pushed, no metrics endpoint |
| Services not exposed beyond the machine | Met | Every compose port bound to 127.0.0.1 |

## V14 Data protection

| Requirement | Status | How |
|---|---|---|
| Personal data inventoried | Met | [data map](../data-map.md) |
| Personal data not in logs | Met | `AccountPrivacyIT` (TC-29) |
| Data minimised towards third parties | Met | Only needed fields to the LLM, accounts masked; Gemini only with an explicit key |
| Retention enforced | Not met | Rule written (ADR-0005), deletion job not built |

## V15 Secure coding and architecture

| Requirement | Status | How |
|---|---|---|
| Fail securely | Met | Fail closed: any dependency failure holds the payment, never a 5xx (TC-30, k6 `es-down`) |
| Module boundaries enforced | Met | Spring Modulith + ArchUnit tests (TC-41) |
| Components kept up to date | Met | Nightly `security.yml` catches new CVEs in unchanged code |

## V16 Security logging and error handling (Level 2)

| Requirement | Status | How |
|---|---|---|
| Security-relevant events logged with who, what, when | Partly | Audit chain: decisions, case actions, approvals, assistant use. List updates are kept as immutable versions, not as audit entries |
| Logs protected from tampering | Met | Hash chain; append-only tables |
| Alerts on security-relevant failures | Met | `RasedAuditChainBroken`, `RasedFailClosedSpike` (alerts.yml, tested with promtool) |

## Summary

Not met: CSP on the UI, MFA for privileged users, retention deletion job. Partly: HTTPS locally, intake rate limit, list updates outside the audit chain. All five are listed in [KNOWN_LIMITATIONS](../06-quality/KNOWN_LIMITATIONS.md) and would come first in a real deployment.
