# Assistant corpus

The documents the AI assistant may quote (ADR-0010). Only files listed in `CHECKSUMS.sha256` are
loaded, and only if their SHA-256 matches: a file changed outside a reviewed pull request is
refused (LLM04, data poisoning).

## Rules for a document

- Markdown, starting with front matter:

  ```
  ---
  title: Screening policy
  access: ALL
  ---
  ```

  `access` says who may receive text from it: `ALL` (analysts, supervisors, admins),
  `SUPERVISOR` (supervisors and admins) or `ADMIN`.
- Every `##` or `###` heading starts a section. The assistant cites sections, so headings start
  with a stable number or ID (`## 4.2 Name match`, `## R.16 Wire transfers`). Renumbering a section
  breaks old citations; add new numbers instead.
- Fake or public information only. No customer data.
- These are summary notes for a portfolio project, not legal advice. The FATF notes are written
  in our own words; the official text is at https://www.fatf-gafi.org.

## After changing a document

```
cd corpus && sha256sum *.md | grep -v README.md > CHECKSUMS.sha256
```

Commit both. On the next start the backend loads the changed documents again (the rest are
skipped because their checksum and embedding model did not change).
