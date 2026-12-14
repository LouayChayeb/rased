# Git workflow

Even solo, work like a team: **one issue per feature, one merge request per issue, a Definition of Done checklist, conventional commits, merge only when the pipeline is green.** In interviews, "I worked with merge requests and a definition of done, even solo" is a strong answer.

## Hosting
GitLab.com (Free). A **merge request (MR)** is a proposed change that is reviewed before merging (GitLab's name for a pull request).

## Branching: trunk-based with short-lived branches (recommendation)

```mermaid
gitGraph
  commit id: "chore: skeleton"
  branch feat/US-08-name-normaliser
  commit id: "feat(screening): NFKC + ICU"
  commit id: "test(screening): jqwik properties"
  checkout main
  merge feat/US-08-name-normaliser
  branch fix/42-tnd-rounding
  commit id: "fix(shared): TND 3 decimals"
  checkout main
  merge fix/42-tnd-rounding
  commit id: "chore(release): v0.1.0" tag: "v0.1.0"
```

- `main` is always releasable and **protected**: no direct pushes; merge only through an MR with a green pipeline.
- Branch names: `feat/US-xx-short-name`, `fix/<issue>-short-name`, `docs/...`, `chore/...`.
- Branches live ≤ 2 days. Rebase on `main` before merging.
- Merge method: **squash merge** with a conventional-commit title (recommendation), so `main` reads as one commit per story/task.

## Issues
- One issue per story (`US-xx`) or task (`T-w.n`), using the issue template: description, linked requirement IDs, acceptance criteria copied from ACCEPTANCE_CRITERIA.
- Labels: `module::screening` etc., `type::feature|bug|docs|chore`, `week::1..6`.
- Milestones = weeks (M0–M6).

## Merge requests
- Title: conventional commit, e.g. `feat(cases): enforce four-eyes rule in domain (US-15)`.
- Description: `Closes #<issue>`, what changed, how it was tested, screenshots for UI.
- **MR template includes the [Definition of Done](../06-quality/DEFINITION_OF_DONE.md) checklist.**
- Self-review: read the diff in GitLab the next morning before merging (recommendation); check every line is understood.

## Commits: conventional commits
`<type>(<scope>): <summary>`, where type ∈ `feat, fix, docs, test, refactor, perf, chore, ci, build` and scope = module (`intake`, `lists`, `screening`, `monitoring`, `cases`, `assistant`, `audit`, `ui`, `infra`).

Examples:
- `feat(lists): store UN list versions with SHA-256`
- `test(screening): fail closed when Elasticsearch stops`
- `docs(adr): ADR-0003 fail closed`

A commit-message lint job (commitlint, recommendation) checks the MR title.

## Releases and tags
- Tag the end of each week: `v0.<week>.0` (e.g. `v0.3.0` after week 3).
- Changelog generated from conventional commits.
- Only tagged weeks go on the CV.

## What never goes into Git
- Secrets (`.env`, keys) → `.gitignore`; secret scanning in CI.
- Real personal data.
- Large binaries (raw list downloads, model files over a few MB) → Git LFS or artefact storage (recommendation); small sample list files for parser tests are fine.

## Database migrations
- Flyway files `V<n>__<description>.sql` are **never edited after merge**. Conflicting version numbers are fixed by renumbering before merge.
