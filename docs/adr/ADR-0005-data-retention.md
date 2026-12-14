# ADR-0005: Personal data and retention

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** NFR-PRIV-01..03, FR-CAS-07

## Context
Payments contain names and account numbers. In a real bank, leaking them into logs, AI prompts or screenshots is a legal breach (Tunisia's INPDP; the EU GDPR). At the same time, AML rules require keeping records (FATF Recommendation 11 asks for at least five years; context for the design, not implemented at that length here) and the audit chain must never be broken.

## Decision
1. **Fake data only.** A seeded generator creates all customers and payments.
2. **Masking:** account numbers shown as `TN59 •••• 1234` everywhere except the case detail screen.
3. **No personal data in logs**, only IDs. A log-scanning test fails the build if an account-number pattern (IBAN-like) appears.
4. **Minimal data to the LLM:** only fields the explanation needs; accounts masked.
5. **Retention (recommendation for the defaults):**
   | Data | Kept | Then |
   |---|---|---|
   | Closed cases, their payments and decisions (test data) | 90 days after closing (configurable `N`) | Deleted by a nightly job |
   | Open cases | Until closed | – |
   | Audit entries | Forever | Never deleted; they store a pseudonymous party ID, not names or accounts, so deleting payments doesn't break the chain |
   | Assistant interactions | Same as their case | Deleted with the case |
   | Raw list files and list versions | Forever | Public data; needed for replay |
6. A **data map** page (`docs/data-map.md`) lists what personal data is stored where.

## Consequences
- Replay is possible while the payment is retained; after deletion, the audit chain still proves *that* a decision with given versions and evidence hash was made. This limit is stated in KNOWN_LIMITATIONS.
- A real deployment would set N from legal advice (typically 5+ years for AML records).

## How we'll know it was right
Log-scanning test (TC-29, TC-34) at zero; retention job test deletes only eligible rows and the verifier still passes afterwards.
