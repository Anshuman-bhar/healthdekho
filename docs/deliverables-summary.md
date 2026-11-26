# Deliverables Summary

> **Provenance:** every deliverable here is **retroactive**. HealthDekho was planned and implemented before BMAD was installed and before these documents were written; BMAD did **not** drive the build (see [Decision trace](#decision-trace)). Statuses are stated honestly: nothing here was deployed to AWS, CI has not run on GitHub, and screenshots are raw and **not yet annotated** (the user must annotate them and capture EV-07 to EV-14; see [evidence/evidence-index.md](evidence/evidence-index.md)). The Docker images were built and the Compose stack was run locally. Test runs, a real-PostgreSQL integration test and a live Amazon Bedrock acceptance run **were executed locally on 2026-11-24**.

| Area | Deliverable | Location/Link | Evidence screenshot | Status |
| --- | --- | --- | --- | --- |
| Business | User stories + acceptance criteria | [epics.md](../_bmad-output/planning-artifacts/epics.md) (6 epics, 34 stories, Given/When/Then); [PRD](../_bmad-output/planning-artifacts/prds/prd-healthdekho-2026-11-24/prd.md); [brief](../_bmad-output/planning-artifacts/briefs/brief-healthdekho-2026-11-24/brief.md); [implementation-readiness.md](../_bmad-output/planning-artifacts/implementation-readiness.md) | TO CAPTURE: EV-12 (epics.md stories and ACs); EV-01 to EV-06 (behaviour the stories describe); optional EV-15 (live Bedrock recommendation, then Register) | Documented – retroactive. Epic 6 partly delivered: 6.2 and 6.6 done, 6.7 in review. Readiness gate: CONCERNS (open Epic 6 stories need decisions or rotation) |
| Model | Domain, ER, API and AI schemas | [domain-model.md](model/domain-model.md); [er-diagram.md](model/er-diagram.md); [api-contract.md](model/api-contract.md); [ai-schema.md](model/ai-schema.md) | TO CAPTURE: EV-07 (ER diagram render) | Documented – retroactive, derived from code and migrations V1/V2, AI contract v2 (`bedrock-rank-v2`); 15 code-vs-README discrepancies listed with refreshed statuses |
| Architecture | C4 views + ADRs + AWS topology | [c4.md](architecture/c4.md); [ADR-001 to ADR-008](architecture/adr/); [aws-topology.md](architecture/aws-topology.md); [architecture spine](../_bmad-output/planning-artifacts/architecture/architecture-healthdekho-2026-11-24/ARCHITECTURE-SPINE.md); [docs index](README.md) | TO CAPTURE: EV-08 (C4 render); EV-09 (ADR list); EV-13 (AWS topology render) | C4 and ADR-001 to ADR-007: Documented – retroactive (ADR-008 Bedrock: accepted and implemented 2026-11-24, live-verified, not deployed). AWS topology proposed, not deployed |
| Delivery | Backlog + tests + CI/CD + release | [backlog.md](delivery/backlog.md); [test-report.md](delivery/test-report.md); [sprint-status.yaml](../_bmad-output/implementation-artifacts/sprint-status.yaml); [ci-cd.md](delivery/ci-cd.md) and [ci.yml](../.github/workflows/ci.yml); [release-notes.md](delivery/release-notes.md) | TO CAPTURE: EV-10 (test-report output and JaCoCo report); EV-11 (sprint-status); EV-14 (ci.yml and ci-cd.md) | Backlog: Documented – retroactive. Tests, run 2026-11-24: backend 46 run/0 failed (9 skipped without the opt-in variables; 0 skipped with real PostgreSQL 18 and live Bedrock), JaCoCo instruction 90.4% and branch 77.5%; frontend 6 passed, build OK, coverage 82.4% statements / 84.2% branches; API acceptance executed with live Bedrock (pass), also against the container stack. CI defined, **not executed on GitHub** (its `containers` job included). Containers: images built and the Compose stack (PostgreSQL 18, backend, frontend) run and tested locally; not deployed. Release notes drafted; v1.0.0 not tagged or deployed |

## Decision trace

Chronological. Dates are from the artifacts; the implementation date is not recorded in the repository except through file timestamps and the session plan.

1. **Plan.** An implementation plan (`plan.md`) was written in the Copilot session state, outside this repository. It set the scope (FR-1 to FR-5, claims out of scope), the modular-monolith shape and the testing intent (including Testcontainers, which was never added; real-PostgreSQL tests were later added without it, see domain-model discrepancy 13).
2. **Implementation by general-purpose coding agents.** The backend (`backend/`), frontend (`frontend/`), migrations, tests (`backend/src/test`, `frontend/src/portal.test.jsx`, `tests/demo-acceptance.mjs`), Compose file, `.github/workflows/ci.yml` and README were produced by general-purpose coding agents following the plan. No BMAD workflow, agent or artifact existed at this point.
3. **BMAD installed after implementation.** BMAD v6.12.4 (modules `core` and `bmm`, IDE `github-copilot`) was installed on 2026-11-24 (`_bmad/_config/manifest.yaml`, install date 2026-11-24T09:15Z, which is 14:45 local).
4. **Retroactive artifacts, written from the existing code on 2026-11-24:**
   1. Product brief and addendum: [brief](../_bmad-output/planning-artifacts/briefs/brief-healthdekho-2026-11-24/brief.md), log [`.memlog.md`](../_bmad-output/planning-artifacts/briefs/brief-healthdekho-2026-11-24/.memlog.md).
   2. PRD: [prd.md](../_bmad-output/planning-artifacts/prds/prd-healthdekho-2026-11-24/prd.md), log [`.memlog.md`](../_bmad-output/planning-artifacts/prds/prd-healthdekho-2026-11-24/.memlog.md), [validation report](../_bmad-output/planning-artifacts/prds/prd-healthdekho-2026-11-24/validation-report.md).
   3. Architecture spine with reviews: [ARCHITECTURE-SPINE.md](../_bmad-output/planning-artifacts/architecture/architecture-healthdekho-2026-11-24/ARCHITECTURE-SPINE.md), log [`.memlog.md`](../_bmad-output/planning-artifacts/architecture/architecture-healthdekho-2026-11-24/.memlog.md), reviews in the `reviews/` folder beside it.
   4. Project knowledge in `docs/`: model documents, C4, AWS topology (proposed) and [ADR-001 to ADR-008](architecture/adr/) (ADR-001 to ADR-007 record implemented decisions retroactively; ADR-008 records Bedrock, accepted and later implemented).
   5. [Epics and stories](../_bmad-output/planning-artifacts/epics.md) and the [readiness gate](../_bmad-output/planning-artifacts/implementation-readiness.md), then [sprint-status.yaml](../_bmad-output/implementation-artifacts/sprint-status.yaml) generated with the BMAD sprint-planning script.
   6. Delivery documents in `docs/delivery/` and the evidence index, with the tests and build **actually run** on 2026-11-24 15:10 to 15:11 +05:30.
   7. **Bedrock implementation and re-verification (2026-11-24, later the same day).** The application provider was moved from an OpenAI-compatible adapter to Amazon Bedrock Converse (contract v2, daily limit, Docker packaging, `PostgresIntegrationTest`, JaCoCo, CI wiring). Tests were re-run at 15:4x to 15:5x +05:30 and the current-state documents were refreshed; point-in-time reviews, validation reports and memlogs were left as written (the PRD and architecture memlogs received one appended change line each). This was done by a coding agent working outside the BMAD workflow.

**Stated plainly: BMAD did not drive the build.** It documented and organised a system that already existed. Where BMAD artifacts and code disagree, the code is right.

## Honest status at a glance

| Topic | State |
| --- | --- |
| Application (FR-1 to FR-5) | Implemented |
| FR-2.7 Amazon Bedrock | **Implemented** (Spring AI Converse; live-verified with `apac.amazon.nova-lite-v1:0` in `ap-south-1`); **not deployed to AWS** |
| Backend tests | Run 2026-11-24: 46 run, 0 failures; 9 skipped without opt-ins, 0 skipped with real PostgreSQL 18 and live Bedrock. JaCoCo instruction 90.4%, branch 77.5% |
| Persistence | Spring Data JPA throughout (8 repositories; `CoreStore` deleted 2026-11-24; no `JdbcTemplate`) |
| Frontend tests and build | Run 2026-11-24: 6 passed; build succeeded; coverage 82.4% statements / 84.2% branches |
| API acceptance (`tests/demo-acceptance.mjs`) | **Executed locally** against the built jar and against the container stack, on PostgreSQL 18 with live Bedrock: pass |
| CI (`ci.yml`) | Defined, **not executed on GitHub** (not a git repository, no remote) |
| Containers | Images built and the Compose stack (PostgreSQL 18, backend, frontend) **run and tested locally** (`scripts/stack.ps1`); not deployed; AWS credentials reach the container as environment variables |
| AWS | Topology proposed, not deployed; no IaC, Secrets Manager, CloudWatch alarms, ECS/ALB/RDS/S3/CloudFront |
| Screenshots | 12 raw, unannotated images (EV-01 to EV-06, EV-15) in `docs/evidence/screenshots/`, captured before the JPA and container changes (UI unchanged); EV-07 to EV-14 and all annotation are for the user |
| Secrets | `SETUP_COMPLETE.md` literals removed; the old values **must still be rotated** (Story 6.1) |
