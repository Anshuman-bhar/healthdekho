# HealthDekho Capstone Readiness Audit

**Date:** 2026-11-24 (audit run 15:33-16:15 +05:30). **Method:** every status below comes from reading the code and configuration, or from a command run during this audit. Nothing was assumed from earlier documents. Legend: ✅ complete, ⚠️ partially complete, ❌ not complete.

**What this audit changed in the repository:** it found that the Bedrock integration, real-database tests, coverage, containers and screenshots were missing or only documented. It then implemented and verified them (Section 11 lists every change). Statuses below are *after* those changes.

**Update 2026-11-24 (17:00-18:30 +05:30, after the original audit):** the Spring Data JPA conversion is done (`CoreStore` deleted; 8 repositories), and the Docker images were built and the stack was run locally with Docker Compose. Rows below were revised in place; the original findings are kept in Section 12 for provenance. Still **not** done: any AWS deployment, any infrastructure code, a real CI run on GitHub, annotated screenshots, secret rotation.

---

## 1. Core application

| Requirement | Status | Evidence found | Files | What's missing | Steps to complete |
|---|---|---|---|---|---|
| Authentication / login | ✅ | JWT (HS256, 30 min) with BCrypt; invalid login 401; protected routes 401; identity taken from the token, never the request. Run: `PostgresIntegrationTest`, `demo-acceptance.mjs`, UI screenshot EV-01. | `identity/SecurityConfiguration.java`, `IdentityService.java`, `IdentityController.java`, `frontend/src/App.jsx` | Login rate limiting; token revocation/refresh. Not required by the assessment. | Optional: add a bucket-based limiter filter. |
| Customer dashboard | ✅ | Own policies only; empty state; isolation proven (Rohan gets 404 for Aarav's policy). EV-01, EV-05b. | `core/PolicyController.java`, `PolicyService.java`, `frontend/src/App.jsx`, `Discover.jsx` | None for scope. | - |
| Policy registration | ✅ | Server-calculated maturity and total; entry-age check; duplicate 409 plus DB partial unique index; transactional schedule creation. Run in JUnit (`PostgresIntegrationTest`) and by the acceptance script. | `core/Rules.java`, `PolicyService.java`, `V1__core.sql` | Start date has no allowed window (a backdated start creates an already-matured policy). Eligibility is computed separately for recommendations (age at today) and registration (age at start date). | Add a start-date window (for example today to +30 days) in `Rules.preview`; reuse one age function in `RecommendationStore.candidates` and `Rules`. About 2 h. |
| Policy search | ✅ | Number, name, or number + DOB; DOB alone rejected 400; bounded page size (<=100); scoped to the caller. | `PolicyService.search`, `CustomerPolicyRepository.java`, `frontend/src/Search.jsx` | None for scope. | - |
| Premium calculation | ✅ | 240 x 1,250.00 = 300,000.00, maturity 2046-11-19; month-end anchoring; HALF_UP rounding. `RulesTest` (11 tests) plus integration assertions. | `core/Rules.java`, `PolicyRecords.java` | - | - |
| Payment processing | ✅ | Partial, multi-item batch, fee-first allocation, one-time 10% fee after the inclusive grace, overpayment 409, idempotency key plus fingerprint, immutable ledger trigger. | `core/LedgerService.java`, `V1__core.sql` | No JUnit test fails a batch halfway to prove rollback; the one-time-fee boundary is unit-tested but not driven through HTTP at a fake date. | Add a failing multi-item batch test (about 1 h). |
| Recommendation feature | ✅ | Live Amazon Bedrock verified (Section 4). | `ai/*`, `frontend/src/Recommendations.jsx` | Client-supplied `dob` is accepted and used for the age filter. | Remove `dob` from the request record; always use the profile DOB (30 min). |
| Validation / error handling | ⚠️ | Bean Validation on records; 400/401/404/409/429/503 observed; Spring's ProblemDetail returned. | controllers, `ResponseStatusException` use | No `@RestControllerAdvice`; field-level error detail is not mapped for the UI. | Add a small `@RestControllerAdvice` that maps `MethodArgumentNotValidException` to field errors (about 2 h). |
| Database integration | ✅ | PostgreSQL 18, Flyway, constraints, real-DB tests. **Spring Data JPA conversion done 2026-11-24:** 8 Spring Data repositories (`ProductRepository`, `CustomerPolicyRepository`, `InstallmentRepository`, `PaymentRepository`, `CustomerRepository` in `core`; `RecommendationRequestRepository`, `RecommendationItemRepository`, `CatalogProductRepository` in `ai`), with `@Lock` queries and a `@Modifying` maturity update. `CoreStore` was deleted; no `JdbcTemplate`, `JdbcClient` or `EntityManager` remains in `backend/src/main`. Original finding (15:33-16:15): one repository, an `EntityManager` store and `JdbcTemplate` in `ai`. Verified by `mvn verify` (46 run, 0 failures; Section 2). | `core/ProductRepository.java`, `CustomerPolicyRepository.java`, `InstallmentRepository.java`, `PaymentRepository.java`, `CustomerRepository.java`, `ai/RecommendationEntities.java`, `ai/RecommendationRepositories.java`, `ai/RecommendationStore.java` | None for the requirement. | - |
| API endpoints | ✅ | 13 routes under `/api/v1`, documented in `docs/model/api-contract.md` and exercised. | controllers | - | - |
| Frontend integration | ⚠️ | Real UI driven against a live backend by an automated browser (12 screenshots, Section 8). Component tests use mocked responses. No asserting browser E2E suite. | `frontend/src/*`, `tests/e2e/capture.mjs` | The capture script takes screenshots; it does not assert results. | Optional: add assertions to `tests/e2e/capture.mjs` and run in CI (about 3 h). |

---

## 2. Testing

| Item | Status | What was executed (this audit) | Not executed |
|---|---|---|---|
| Backend unit tests | ✅ | `mvn -B -ntp verify` (2026-11-24 17:00-18:30): **46 run, 0 failures, 9 skipped** without the opt-in variables (the live Bedrock test plus the 9 database tests). With `TEST_DB_URL` (container PostgreSQL 18, disposable database) and `RUN_AI_SMOKE`: **46 run, 0 failures, 0 skipped**. Per class: `BedrockAdapterTest` 4, `BedrockLiveSmokeTest` 1, `RecommendationServiceTest` 21, `RecommendationStoreIntegrationTest` 2, `RulesTest` 11, `PostgresIntegrationTest` 7. Earlier run (original audit): 44 run. | - |
| Backend integration tests (real PostgreSQL) | ✅ | 9 tests need `TEST_DB_URL`. `PostgresIntegrationTest` (7): Flyway history, 401s, seeded sample and isolation, one-active-policy DB constraint, immutable payments, registration to settlement, provider-unconfigured 503 audit. `RecommendationStoreIntegrationTest` (2, new): persisted items, selection allowed once, owner isolation, `STALE`, daily count. | Not run in CI; Testcontainers not used. Running the JVM on Windows against the **container** PostgreSQL fails with `invalid value for parameter TimeZone Asia/Calcutta` unless `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Kolkata` is set (the containers run UTC and are unaffected). |
| Live Bedrock test | ✅ | `BedrockLiveSmokeTest` against `apac.amazon.nova-lite-v1:0` in `ap-south-1` (passes through the strict validator); also exercised from inside the backend container (Section 5). | Not run in CI by design. |
| Frontend tests | ✅ | `npm test`: 6 passed. `npm run build` succeeded. | - |
| Acceptance (HTTP) | ✅ | `node tests/demo-acceptance.mjs` with `TEST_EXPECT_AI=true`: **PASS** on a fresh disposable DB with live Bedrock, including registration from a recommendation; **PASS** again against the container stack (throwaway `hdtest` project). | - |
| Container tests | ✅ | `tests/container-smoke.mjs` and `tests/e2e/container-ui-check.mjs` (browser through nginx: no CSP, console or API errors) PASSED on a throwaway stack (`docker compose -p hdtest`, ports 8082/5434, removed with `down -v`). `tests/container-readonly-check.mjs` PASSED on the main stack. | Not run in CI. |
| Coverage | ✅ | Backend JaCoCo: **90.4% instructions, 77.5% branches** (re-run 2026-11-24 17:57, after the JPA conversion; the original audit measured 84.6% / 73.3%). Frontend: **82.4% statements, 84.2% branches** (`npm run test:coverage`). | Coverage is not enforced as a CI gate. |
| Build success | ✅ | Backend jar built; frontend production bundle built; both Docker images built (backend about 636 MB, frontend about 74 MB; non-root; no secret strings in layers). | - |
| CI workflow | ❌ | `.github/workflows/ci.yml` is written (jobs `backend` with a PostgreSQL service, `frontend`, `containers` building the images, `acceptance`). | **Never executed.** The folder is not a git repository and has no remote. |

Commands for the missing item and for the container stack:

```powershell
# CI: needs a GitHub repository
git init; git add .; git commit -m "HealthDekho capstone"; git remote add origin <your repo URL>; git push -u origin main
# Full local container stack (needs Docker running; DB_PASSWORD and JWT_KEY come from .env)
.\scripts\stack.ps1 up        # status | logs -Service backend | down (keeps the database volume)
```

---

## 3. Database

| Item | Status | Evidence |
|---|---|---|
| PostgreSQL integration | ✅ | Real-DB tests pass; app runs on PostgreSQL 18. |
| Flyway migrations | ✅ | V1 (core) and V2 (AI audit) applied cleanly on empty databases several times; `ddl-auto=validate`. |
| Seed/demo data | ✅ | V10/V11 (demo profile only): three customers, three products, two policies, installments, payments, AI samples. Matches the assessment's sample values. |
| ER model consistency | ⚠️ | 7 tables match the assessment's logical design with these **physical differences** (allowed by the assessment): `active` boolean instead of `status`; `frequency`/`premium` column names; no stored `payment_status` or `total_premium_payable` (derived); payments split into principal and penalty; the AI request table stores `prompt_context` (no raw goals) instead of `insurance_goals`/`preferred_term`/`preferred_policy_type` columns. |
| Connection configuration | ✅ | `DB_URL`/`DB_USER`/`DB_PASSWORD` from the environment; no secret in the repo. |

**Fully functional?** Yes for all FR-1 to FR-5. **Missing work:** demo migrations V10/V11 share the Flyway version space with future production migrations, so a later `V3` would be rejected on a demo database (use a separate demo version range or a separate location and out-of-order setting).

---

## 4. AI feature

| Question | Answer |
|---|---|
| A. Is AI implemented? | **Yes.** Spring AI behind a `RecommendationModel` interface; DB-only candidates; strict validation; audit rows; save and register flow. |
| B. Working with a real LLM? | **Yes, verified.** Amazon Nova Lite through Bedrock Converse, in the unit-level live test, the full API acceptance test and the UI screenshot EV-15. |
| C. Mocked/stubbed/disabled/provider-agnostic? | Unit tests use stubs. At runtime it is a **Bedrock-only** implementation (no provider switch). With blank `AWS_REGION` or `BEDROCK_MODEL_ID` it **fails closed** (503). |
| D. Bedrock integrated? | **Yes** (Section 6). |
| E. Code still needed for Bedrock? | **None required to operate.** Only environment and AWS-side tasks remain (Section 6). |

Verified AI facts: the prompt contains no DOB, exact age, identity or raw goals text, only `type`, `termMonths`, matched `goalTypes`, an age decade, and the catalog candidates. Responses are accepted only if the codes are in the candidate list and the structure is exact. An item whose stated reason is false is dropped and the rest are shown. The rationale text is **model-written** (20-200 characters, numbers only from the request, no promise words). Real finding fixed during this audit: Nova Lite once mislabelled a reason, and the old all-or-nothing validator returned 503; the validator is now per item.

**Weaknesses to be aware of:** one model verified; no measured invalid-output rate (sprint story 6.7 remains in review); live tests use synthetic data only.

---

## 5. AWS / deployment

**Verdict: A. Architecture only** (the container images are built and run locally with Docker Compose, but nothing is deployed to AWS).

| Component | Status | Evidence |
|---|---|---|
| API (ECS/App Runner/EC2) | ❌ | Only the proposal in `docs/architecture/aws-topology.md`. `backend/Dockerfile` is **built and runs locally** (about 636 MB, non-root uid 10001), but no ECR repository or ECS service exists. |
| Database (RDS) | ❌ | Proposed only. Locally: `postgres:18` container with named volume `healthdekho_pgdata`. |
| Frontend (S3 + CloudFront) | ❌ | Proposed only. `frontend/Dockerfile` and `nginx.conf.template` are **built and run locally** (about 74 MB, non-root nginx; `/actuator/` returns 404 publicly). |
| Secrets (Secrets Manager) | ❌ | Proposed. The app reads secrets from environment variables, so it is compatible. `DB_PASSWORD` and `JWT_KEY` in `.env` are still the values exposed earlier in `SETUP_COMPLETE.md` and must be rotated. |
| Monitoring | ⚠️ | Health endpoint `/actuator/health` exists (unauthenticated, health only) and gates the compose `depends_on`. No dashboards or alarms. |
| Logging | ⚠️ | Console logs only; failure logs record the exception class name only. No CloudWatch setup. |
| AI provider (Bedrock) | ⚠️ | Works from a developer machine and from the backend container, using AWS credentials passed as environment variables (visible via `docker inspect`). Not tested under an IAM role. |
| Infrastructure as code | ❌ | None (no Terraform, CloudFormation or CDK). |
| Docker readiness | ✅ locally, ❌ in CI | Images built and run (2026-11-24); `compose.yaml` (project `healthdekho`, no profile): PostgreSQL 18, backend, frontend; health-gated `depends_on`; backend not published; loopback ports 8081 (frontend) and 5433 (PostgreSQL); `scripts/stack.ps1` manages it. Flyway applied V1, V2, V10, V11 at start; all 3 containers healthy; login, dashboard, search and a live Bedrock recommendation, registration and 500.00 payment worked through nginx. `down` then `up` kept the data. The CI `containers` job has never run. |

---

## 6. Amazon Bedrock

| Item | Status | Detail |
|---|---|---|
| AWS SDK dependency | ✅ | Transitive via `spring-ai-bedrock-converse` (BOM 1.1.0). |
| Bedrock runtime client | ✅ | Built inside `BedrockProxyChatModel` (`ai/RecommendationProvider.java`). |
| IAM usage | ⚠️ | Default credential chain; works with the local profile. No least-privilege policy created or tested; no role-based test. |
| Region configuration | ✅ | `AWS_REGION` -> `healthdekho.ai.region`. |
| Model configuration | ✅ | `BEDROCK_MODEL_ID` -> `healthdekho.ai.model`. |
| Inference profile | ✅ | Works with an inference profile ID (`apac.amazon.nova-lite-v1:0`). |
| Spring AI Bedrock connector | ✅ | `BedrockProxyChatModel` (Converse). |
| Environment variables | ✅ | `AWS_REGION`, `BEDROCK_MODEL_ID`, `BEDROCK_MAX_TOKENS`, `AI_DAILY_LIMIT_PER_CUSTOMER`; credentials from the AWS chain. |
| Cost controls | ⚠️ | Implemented: 600 output-token cap, temperature 0, daily limit (20 per customer per 24 h), timeouts, one attempt. Missing: AWS Budget or billing alarm. |
| Error handling | ✅ | 503 (unavailable, invalid output), 429 (limit); audit outcomes `PROVIDER_FAILURE`, `INVALID_OUTPUT`, `EMPTY`, `STALE`; no provider text leaks. Throttling is covered by a stub test; AccessDenied was not tested live. |

### Tasks required to finish Bedrock (easiest to hardest)

1. **Restart your own backend with the new code and variables** (10 min). The server on port 8080 is still the old jar. In the shell that starts it set `$env:AWS_REGION='ap-south-1'; $env:BEDROCK_MODEL_ID='apac.amazon.nova-lite-v1:0'`, rebuild (`cd backend; .\mvnw.cmd clean package`), then start the jar.
2. **Try a second model** (15 min): set `BEDROCK_MODEL_ID=global.anthropic.claude-haiku-4-5-20251001-v1:0` and run the live smoke test (`RUN_AI_SMOKE=true`). Files: none.
3. **Measure the invalid-output rate** (2 h, story 6.7): add a test or script that makes about 50 synthetic requests and counts `INVALID_OUTPUT` in `ai_recommendation_request`. Files: `ai/BedrockLiveSmokeTest.java` or a new script.
4. **Create a least-privilege policy** (1 h): allow only `bedrock:InvokeModel` on the chosen inference-profile ARN and the underlying foundation-model ARNs in the profile's regions. Test with `aws sts assume-role` credentials exported as `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_SESSION_TOKEN`, then run the live smoke test.
5. **Add cost alarms** (1 h): an AWS Budget and a CloudWatch alarm on `InvocationCount`/`InputTokenCount` for the model.
6. **Run under an AWS task role** (part of AWS deployment, hardest): ECS task role with the policy above; no code change expected; add a bedrock-runtime VPC endpoint.

---

## 7. BMAD requirements

| Deliverable | Status | Location |
|---|---|---|
| Brief | ✅ | `_bmad-output/planning-artifacts/briefs/brief-healthdekho-2026-11-24/brief.md` |
| PRD (validated "Good") | ✅ | `.../prds/prd-healthdekho-2026-11-24/prd.md` |
| Epics and stories (34 stories) | ✅ | `_bmad-output/planning-artifacts/epics.md` |
| Architecture spine (lint 0 findings) | ✅ | `.../architecture/architecture-healthdekho-2026-11-24/ARCHITECTURE-SPINE.md` |
| ADRs (8) | ✅ | `docs/architecture/adr/` |
| C4 views | ✅ | `docs/architecture/c4.md` |
| AWS topology | ⚠️ | `docs/architecture/aws-topology.md` is a **proposal**, not deployed |
| Sprint planning (validated) | ✅ | `_bmad-output/implementation-artifacts/sprint-status.yaml` |
| Backlog, test report, CI/CD, release notes | ✅ | `docs/delivery/` |
| Evidence index, deliverables summary | ✅ | `docs/evidence/evidence-index.md`, `docs/deliverables-summary.md` |

**Overall:** the BMAD documents are complete **as retroactive documentation**. BMAD (v6.12.4) was installed after the code was written, and the documents say so. Readiness gate is CONCERNS because of the open items above.

---

## 8. Screenshot readiness

Raw (unannotated) screenshots are in `docs/evidence/screenshots/` with a `manifest.json`. They were captured automatically by `tests/e2e/capture.mjs` from the real UI against a disposable demo database. **You must annotate them.**

| EV | Status | What is needed |
|---|---|---|
| EV-01 Dashboard (Aarav) | ✅ captured (raw) | Annotate. |
| EV-02 Available products | ✅ captured (raw, plus EV-02b for Rohan) | Annotate. |
| EV-03 Registration | ✅ captured (preview and confirmation) | Annotate. |
| EV-04 Payment | ✅ captured (receipt and remaining) | Annotate. |
| EV-05 Search and isolation | ✅ captured (found / not found) | Annotate. |
| EV-06 Provider unavailable | ✅ captured | Annotate. |
| EV-07 ER diagram | ⚠️ can take now | Open `docs/model/er-diagram.md` in a viewer that renders Mermaid (GitHub, or a VS Code Mermaid extension). |
| EV-08 C4 | ⚠️ can take now | Same as EV-07 with `docs/architecture/c4.md`. |
| EV-09 ADR list | ✅ can take now | Open `docs/README.md`. |
| EV-10 Test output | ✅ can take now | Run the commands in Section 2 and screenshot the terminal and `backend/target/site/jacoco/index.html`. |
| EV-11 Sprint status | ✅ can take now | Open the YAML file. |
| EV-12 Epics and stories | ✅ can take now | Open `epics.md`. |
| EV-13 AWS topology | ⚠️ can take now | Mermaid viewer; label it "proposed, not deployed". |
| EV-14 CI | ⚠️ partly blocked | The workflow file can be shown now. A real run needs a GitHub repository. |
| EV-15 Live Bedrock | ✅ captured (recommendation and registration) | Annotate. |

---

## 9. Final readiness

| Area | Status | Completion % (original audit → 2026-11-24 update) |
|---|---|---|
| Core application (FR-1 to FR-5) | ✅ | 92 → 92 (exception handler, start-date window, DOB handling still open) |
| Testing and coverage | ✅ | 85 → 90 (46 tests; 90.4% / 77.5% backend coverage; container tests; CI still never run) |
| Database | ✅ | 90 → 95 (Spring Data JPA complete; demo-migration version space still open) |
| AI and Bedrock (in application) | ✅ | 88 → 90 (persistence now covered by `RecommendationStoreIntegrationTest`; invalid-output rate still unmeasured) |
| BMAD documentation | ✅ | 90 → 90 |
| Evidence screenshots | ⚠️ | 45 → 45 (7 of 15 IDs captured raw, 0 annotated; UI unchanged since capture) |
| Containerization | ⚠️ | 60 → 90 (images built, stack run and tested locally; CI job never run; credentials as env vars) |
| AWS deployment | ❌ | 10 → 10 (documented only) |

1. **Overall project completion (assessment scope, weighted app 40 / AI 15 / testing 15 / DB 10 / BMAD 10 / evidence 10): about 87%.** Arithmetic: 92 × 0.40 = 36.8; 90 × 0.15 = 13.5; 90 × 0.15 = 13.5; 95 × 0.10 = 9.5; 90 × 0.10 = 9.0; 45 × 0.10 = 4.5; total **86.8**. (Original audit: 36.8 + 13.2 + 12.75 + 9.0 + 9.0 + 4.5 = 85.25, about 85%.) Containerization is not one of the weighted areas. If AWS deployment counted for 10% of the grade: 86.8 × 0.90 + 10 × 0.10 = 79.1, about **79%** (original: 85.25 × 0.90 + 1.0 = 77.7, about 78%). The percentages per area are judgement, not measurements.
2. **Remaining implementation work: about 13%** of the assessment scope (exception handler, start-date window, DOB handling, evidence). The Spring Data JPA conversion is no longer in this list.
3. **Documentation completion: about 92%** (all produced and now current; retroactive; annotated evidence pending).
4. **Evidence completion: about 45%** (raw screenshots for 7 of 15 IDs; no annotations; no real CI run).
5. **Estimated hours remaining:** about 10-12 h for assessment scope (implementation hardening about 5-6 h: exception handler 2 h, DOB and start-date rules 2.5 h, failing-batch test 1 h; evidence 4 h including annotation; first CI run 1 h; final pack 1 h). **Add about 16-24 h** if AWS deployment with infrastructure code is required. These are estimates, not measurements (original estimate: 16-20 h, which included 6-8 h for the JPA conversion).

---

## 10. Action plan

**Phase 1 - Critical missing implementation**

| Task | Priority | Effort | Prerequisites | Completion proof |
|---|---|---|---|---|
| Rotate the DB password and JWT key that were in `SETUP_COMPLETE.md` (still the values in `.env`) | P0 | 30 min | Access to your database and `.env` | New values in `.env`; app restarts and logs in |
| Restart your native backend with Bedrock variables (the containerized stack already has them) | P0 | 10 min | AWS profile on your machine | `POST /recommendations` returns 201 in the UI |
| Add `@RestControllerAdvice` with field errors | P1 | 2 h | None | New MockMvc test returns structured 400 |
| Remove client `dob` from recommendations and bound the start date | P2 | 2.5 h | None | New tests for both rules |

*Done since the original audit (removed from this list): convert persistence to Spring Data JPA repositories (2026-11-24).*

**Phase 2 - Bedrock integration** (code is done; hardening only): tasks 2-5 of Section 6.

**Phase 3 - AWS deployment** (only if required): write infrastructure code (VPC, RDS, ECS Fargate, ALB, S3/CloudFront, Secrets Manager, CloudWatch), push the already-built images to ECR, run Flyway without the demo profile, attach the task role (replacing the environment-variable AWS credentials used locally). 16-24 h. Proof: `curl https://<alb>/actuator/health` returns UP and a Bedrock recommendation succeeds from the deployed URL.

**Phase 4 - Testing verification:** push to GitHub and get a green CI run, including the new `containers` job (1 h); optionally add assertions to the browser script (3 h). Proof: Actions run URL. *(Building the images and starting the stack locally is done; `.\scripts\stack.ps1 status` shows all three containers healthy.)*

**Phase 5 - Screenshot collection:** annotate the 12 raw images (2 h); capture EV-07 to EV-14 (2 h). Proof: files named by EV ID in `docs/evidence/screenshots/`.

**Phase 6 - Final submission:** fill the BMAD slides from `docs/deliverables-summary.md`; state clearly that BMAD artifacts are retroactive; rotate secrets; remove `SETUP_COMPLETE.md` or keep the redacted version; zip without `node_modules`, `target`, `.env`. Proof: a clean clone builds with the README commands.

---

## 11. What this audit changed

- **Bedrock implemented**: `backend/pom.xml`, `ai/RecommendationProvider.java`, `ai/Ranking.java`, `ai/RecommendationService.java`, `ai/RecommendationStore.java`, `application.properties`.
- **Model-written rationale and per-item validation**, plus a per-customer daily limit.
- **New tests**: `BedrockAdapterTest`, `BedrockLiveSmokeTest`, `PostgresIntegrationTest`; `RecommendationServiceTest` extended to 21 tests; old OpenAI tests removed.
- **Coverage**: JaCoCo in `pom.xml`; frontend `npm run test:coverage`.
- **Health endpoint** (`spring-boot-starter-actuator`, health only).
- **Containers**: `backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf`, `.dockerignore`, `compose.yaml` profile `app` (as written at the time; superseded, see Section 12).
- **CI**: PostgreSQL service and coverage artifact in `.github/workflows/ci.yml` (not executed).
- **Evidence**: `tests/e2e/capture.mjs`, `docs/evidence/screenshots/`; acceptance script extended with a live-AI step.
- **Docs refreshed** to the current state; `SETUP_COMPLETE.md` corrected.
- Your servers on ports 8080 and 5432 and your `.env` were **not touched**.

---

## 12. Follow-up changes, 2026-11-24 (17:00-18:30 +05:30)

**Original findings that this section supersedes (kept for provenance):** Database integration was "✅ for function, ⚠️ for the Spring Data JPA requirement" (one repository, `CoreStore` on an `EntityManager`, `JdbcTemplate` in `ai`); tests were 44 run with 84.6% instruction and 73.3% branch coverage; Docker images were unbuilt ("no daemon"); completion was about 85% (about 78% with AWS counted), with 16-20 h remaining.

- **Spring Data JPA**: `CoreStore.java` deleted. New package-private repositories in `core` (`ProductRepository`, `CustomerPolicyRepository`, `InstallmentRepository`, `PaymentRepository`) beside the public `CustomerRepository`; `ai` gained `RecommendationEntities.java` (entities `RecommendationRequest` with a `jsonb` `promptContext`, `RecommendationItem`; read-only `@Immutable` views `CatalogProduct`, `HeldPolicy`) and `RecommendationRepositories.java` (3 repositories). `PolicyService`, `LedgerService` and `RecommendationStore` use them; business logic and method signatures are unchanged. 8 repositories in total.
- **Tests**: `RecommendationStoreIntegrationTest` (2 tests) added; 46 tests, JaCoCo 90.4% / 77.5%.
- **Containers**: `compose.yaml` rewritten (project `healthdekho`, no profile, volume `healthdekho_pgdata`); `frontend/nginx.conf.template`; `scripts/stack.ps1`; `tests/container-smoke.mjs`, `tests/container-readonly-check.mjs`, `tests/e2e/container-ui-check.mjs`; CI `containers` job. `application.properties` gained `server.shutdown=graceful` and `spring.lifecycle.timeout-per-shutdown-phase=20s`.
- **Main stack data**: the stack's database is a **clone** of the native PostgreSQL data (customers 3, policies 6, installments 323, payments 8, `ai_requests` 8), made with a read-only `pg_dump`/`pg_restore`; the native database was not modified. A pre-existing volume `capstoneproject_healthdekho-db` (empty of application tables, different password) was left untouched.
- **Still open**: AWS deployment and infrastructure code; a real CI run; annotated screenshots (the raw ones predate the JPA and container changes; the UI is unchanged); rotation of `DB_PASSWORD` and `JWT_KEY`; client-supplied `dob` on `/recommendations`; unbounded start date; no `@RestControllerAdvice`; demo Flyway versions sharing the production version space.
