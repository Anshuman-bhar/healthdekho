# Backlog

> Prioritized open work. Source of truth for story detail is [epics.md](../../_bmad-output/planning-artifacts/epics.md); live status is [sprint-status.yaml](../../_bmad-output/implementation-artifacts/sprint-status.yaml). **Owners are TBD** because no named individuals exist in the project. Priorities are a proposal, not a commitment. Provenance: written retroactively on 2026-11-24.

## Prioritized items

| Priority | Story | Item | Why now | Status | Blocked by | Owner |
| --- | --- | --- | --- | --- | --- | --- |
| P0 | 6.1 | **Rotate** the database password and JWT key that were exposed in `SETUP_COMPLETE.md` (literals are now removed from the file, but the old values must still be rotated); cover local secret files in `.gitignore` (`.env` is covered; `SETUP_COMPLETE.md` is not) | The exposed values remain valid until rotated; do this before the repository is shared | ready-for-dev (partly done: literals removed) | none | TBD |
| P1 | n/a | Run `ci.yml` once on GitHub (now including the `containers` job) and record the result in [test-report.md](test-report.md) (the acceptance script itself was executed locally on 2026-11-24 with live Bedrock and passed) | CI is defined, not executed; the folder is not a git repository and has no remote | ready-for-dev (action, no story) | A GitHub remote | TBD |
| P1 | n/a | Annotate the 12 raw screenshots in `docs/evidence/screenshots/` and capture EV-07 to EV-14 | Raw captures predate the JPA and container changes (UI unchanged); none is annotated | ready-for-dev (action, user) | none | User |
| P2 | 6.4 | Define customer eligibility once (catalog, registration, recommendations); add an architecture test for the package rule | Two implementations can drift; a product can be recommended then rejected | ready-for-dev | OQ-4 only if behaviour should change | TBD |
| P2 | 6.3 | Bound the registration start date | Backdated starts create already-matured, overdue policies; any date up to year 9999 is accepted | backlog | **Decision:** allowed window and pre-inception status (OQ-2) | TBD |
| P3 | 6.5 | Separate demo and production Flyway versions | A future production `V3` would be rejected on any database that applied demo `V10`/`V11`; do this before the next production migration | backlog | **Decision:** timestamped versions or repeatable demo scripts | TBD |
| P3 | n/a | Server-side `dob` on recommendation requests, login rate limiting, token revocation, `@ControllerAdvice`, AWS deployment and IaC (Secrets Manager, CloudWatch alarms, ECS/ALB/RDS/S3/CloudFront) | Known gaps; no story yet | backlog | Decisions | TBD |

## Done since the first draft (2026-11-24)

| Story | Item | State |
| --- | --- | --- |
| 6.2 | Real-PostgreSQL integration tests | **done**: `PostgresIntegrationTest` (7 tests) and, since the JPA conversion, `RecommendationStoreIntegrationTest` (2 tests) passed against PostgreSQL 18 (Testcontainers not used; they need a disposable database via `TEST_DB_URL`) |
| n/a | Spring Data JPA conversion | **done** 2026-11-24: `CoreStore` deleted; 8 Spring Data repositories; no `JdbcTemplate` left; `mvn verify` 46 run, 0 failures |
| n/a | Build and run the container images | **done** 2026-11-24: `compose.yaml` stack (PostgreSQL 18, backend, nginx frontend) built and run locally with `scripts/stack.ps1`; container smoke, browser and acceptance checks passed. Not deployed to AWS; CI `containers` job not yet run |
| 6.6 | Bedrock adapter behind `RecommendationModel` | **done**: `RecommendationProvider` uses Spring AI Bedrock Converse; `BedrockAdapterTest` passes without network |
| 6.7 | Bedrock cut-over with an opt-in synthetic smoke test kept out of default CI | **done** for the application (live-verified with `apac.amazon.nova-lite-v1:0` in `ap-south-1`; `BedrockLiveSmokeTest` is opt-in). Not deployed to AWS; no CI OIDC role exists |

## Verification debt (not new features)

- The stories still at `review` are implemented and now have executed evidence from `PostgresIntegrationTest`, `RecommendationStoreIntegrationTest`, local runs of `tests/demo-acceptance.mjs` and the container checks, but they have not been through a formal code review (`bmad-code-review`) or a CI run, so they stay at `review`.
- Frontend tests cover six scenarios (coverage 82.4% statements / 84.2% branches); there is no browser end-to-end test that asserts results in CI (`tests/e2e/container-ui-check.mjs` is run by hand). The evidence walkthrough is listed in [../evidence/evidence-index.md](../evidence/evidence-index.md); the raw screenshots must be annotated by the user.

## Deferred, no story yet (no recorded decision or owner)

From the architecture spine "Deferred" list and the PRD open questions:

- Installment concurrency hardening (`@Version` or an enforced lock rule) if any new path assesses fees without the customer lock.
- Platform currency: Spring Boot 3.5.7 and Spring AI 1.1.0 upgrade track.
- Token revocation, refresh tokens, rate limiting and login throttling.
- Observability beyond the health endpoint (structured logs, metrics, tracing), timeout and migration-at-deploy policy.
- Environments and deployment: staging/production profiles, TLS, the proposed AWS topology ([aws-topology.md](../architecture/aws-topology.md), not deployed).
- Non-functional targets (OQ-5) and regulatory and data-protection scope (OQ-6); accessibility audit (NFR-9); name-search intent (OQ-7); seed fixture date (OQ-8).
- Inactive-customer inconsistencies (domain-model discrepancy 15).
- Claims (FE-1), public sign-up and a staff console: out of scope.

## Documentation follow-ups

- PRD decision D-7 and the PRD `.memlog.md` say frontend tests were not run; they were run on 2026-11-24 (6 passed). Update on the next PRD refresh (the memlog is point-in-time history and is not edited).
- The README and docs say PostgreSQL 18 was tested; `SETUP_COMPLETE.md` still records a local run on 17.10 (discrepancy 7), while the 2026-11-24 integration and acceptance runs used PostgreSQL 18.
