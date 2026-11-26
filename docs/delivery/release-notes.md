# Release Notes: v1.0.0

> **Release status:** v1.0.0 is the version in `backend/pom.xml` (`healthdekho-1.0.0`) and `frontend/package.json`. No release, tag or deployment was made by this documentation work; the notes describe what the repository contains as verified on 2026-11-24 (refreshed after the Amazon Bedrock implementation). Provenance: retroactive; BMAD did not drive the build.

## Scope: what v1.0.0 delivers

| Feature | Delivered behaviour | Verification state |
| --- | --- | --- |
| FR-1 Sign in, dashboard, available products | Email and password login, 30-minute HS256 JWT held in browser memory, own-policy dashboard, catalog that excludes actively held products, strict ownership isolation (404 for others' data). | Real-PostgreSQL integration test passed (login 401s, seeded sample, isolation); client tests passed; acceptance script passed once locally |
| FR-2 AI recommendations | Up to three ranked products, chosen only from backend-computed candidates; **Amazon Bedrock Converse** ranking; model output validated strictly (structure) and per item (reason true for real product facts; rationale 20 to 200 plain characters, no promissory words, numbers only from the input); every attempt audited; per-customer daily limit (429); explicit 503 and no static fallback when the provider fails. | 21 service tests, 4 stubbed-adapter tests, integration test (unconfigured provider: 503 plus audit row), opt-in live smoke test, live acceptance run passed (`apac.amazon.nova-lite-v1:0`, `ap-south-1`) |
| FR-3 Registration and schedule | Preview and atomic registration with a full installment schedule, inclusive age limits, month-end-safe due dates, one active policy per customer and product (database partial unique index), `ACTIVE` to `MATURED` lifecycle. | Schedule and eligibility rules unit-tested; registration, duplicate 409 and the database index covered by the integration test; rollback and the `MATURED` transition **not tested** |
| FR-4 Premium payments | Policy summary and schedule, once-only 10% penalty after the inclusive one-month grace, fee-first allocation, partial and multi-installment payments, idempotency keys, immutable ledger. A payment is an internal ledger entry; no money moves. | Penalty and allocation unit-tested; idempotent replay, overpayment 409 and the immutability trigger covered by the integration test |
| FR-5 Scoped search | Search by number, name, or number plus date of birth, always limited to the signed-in customer, paged and ordered. | Client and integration tests passed; paging bounds **not tested** server-side |

Reference figures (Aarav): 240 installments of 1,250.00, total 300,000.00, maturity 2046-11-19; installment 2 penalty 75.00 on 2027-01-21 (outstanding 825.00).

Test and build evidence (2026-11-24, latest run 17:00-18:30 +05:30): backend `mvn verify` 46 run, 0 failures, 9 skipped without opt-ins (with the opt-ins, a real PostgreSQL 18 and live Bedrock: 46 run, 0 skipped); JaCoCo instruction 90.4%, branch 77.5%; frontend `npm test` 6 passed, coverage 82.4% statements / 84.2% branches; `npm run build` succeeded; `tests/demo-acceptance.mjs` passed with live Bedrock on a fresh disposable PostgreSQL 18 and again against the container stack, together with `tests/container-smoke.mjs` and a browser check through nginx. Details and the full FR mapping are in [test-report.md](test-report.md).

## AI provider state

- **Now:** Spring AI Amazon Bedrock **Converse** (`spring-ai-bedrock-converse`, BOM 1.1.0) configured by `AWS_REGION`, `BEDROCK_MODEL_ID`, optional `BEDROCK_MAX_TOKENS` (default 600) and `AI_DAILY_LIMIT_PER_CUSTOMER` (default 20). Credentials come from the AWS default chain; none is stored in the repository. With a blank region or model, recommendations report service unavailable (503) and every other flow keeps working. The OpenAI adapter and `AI_API_KEY`, `AI_BASE_URL`, `AI_MODEL` were removed.
- **Prompt contract v2** (`bedrock-rank-v2`): the model sees type, term, goal types, an age band and candidate codes only, and writes a constrained rationale sentence. Audit rows store the model as `bedrock:<modelId>`.
- **Not done:** no AWS deployment, IAM role, Secrets Manager entry or infrastructure code; no evaluation of invalid-output or dropped-item rates over many requests. v1.0.0 uses Bedrock from a developer machine only; do not describe it as deployed on AWS.

## Not in v1.0.0

Claims (FE-1), public sign-up, password reset, refresh tokens, multi-factor authentication, a staff console, real money movement, deployment automation, AWS infrastructure. The container definitions (`backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf.template`, `compose.yaml`, `scripts/stack.ps1`) are **built and run locally** (PostgreSQL 18, backend and nginx frontend on http://localhost:8081); nothing is deployed to AWS, and the AWS credentials reach the container as environment variables (visible through `docker inspect`; use a task role on AWS).

## Known limitations

1. **Verification is incomplete.** `.github/workflows/ci.yml` (including its `containers` job) has **not run on GitHub**; the 12 screenshots are raw and unannotated and EV-07 to EV-14 are not captured; the `ACTIVE` to `MATURED` transition and payment-batch rollback have no test.
2. **Secrets exposure.** The literal `DB_PASSWORD` and `JWT_KEY` values were removed from `SETUP_COMPLETE.md`, but they were exposed there and **must still be rotated** (Story 6.1); the file is not git-ignored.
3. **Open start-date rule.** Any start date on or after the date of birth is accepted; backdated starts create already-matured policies with overdue installments (Story 6.3).
4. **Eligibility is defined twice**, with different age bases for recommendation and registration (Story 6.4). A client-supplied `dob` on a recommendation request is still accepted.
5. **Demo and production Flyway versions share one number space** (Story 6.5).
6. **No non-functional targets**, accessibility audit, regulatory assessment, login rate limiting or token revocation; observability is limited to the health endpoint; no `@ControllerAdvice` (Spring default `ProblemDetail`). Persistence uses Spring Data JPA throughout (8 repositories; the `CoreStore` and `JdbcTemplate` code was removed on 2026-11-24).
7. **Platform currency.** Spring Boot 3.5.7 and Spring AI 1.1.0 are reported as behind current releases; no upgrade track is decided.
8. The `demo` profile and its public fixture password are for disposable databases only.

### Discrepancies between code, README and plan

Copied from [domain-model.md](../model/domain-model.md#discrepancies) with their 2026-11-24 status; all 15 are included.

| # | Topic | Plan or README says | Code does |
| --- | --- | --- | --- |
| 1 | Module layout | Plan: features identity, catalog, policies, billing, recommendations, search | Three packages: `identity`, `core` (catalog, policies, billing, search together), `ai` |
| 2 | Recommendation rationale | Plan: model returns structured code, rank, rationale, suitability | **Resolved:** contract v2 returns a model-written rationale that is rule-checked; items failing verification are dropped |
| 3 | Recommendation DOB | Age comes from the authenticated profile unless omitted | **Open:** client may supply `dob` and it is used for age; registration uses the profile DOB |
| 4 | Idempotency storage | Persisted request identity | `request_key` and `fingerprint` columns on `premium_payment`; no separate table |
| 5 | Error body | Consistent ProblemDetail body | Spring default `ProblemDetail`; no custom fields |
| 6 | Prompt version in demo data | n/a | Demo rows use `rec-v1` (historic sample); runtime writes `bedrock-rank-v2` |
| 7 | Database version | README: tested with 18 | `SETUP_COMPLETE.md` records a 17.10 run; the 2026-11-24 integration and acceptance runs used 18; CI and Compose use 18 |
| 8 | Provider | README: OpenAI-compatible service | **Resolved:** Bedrock Converse implemented; OpenAI removed; README updated; not deployed to AWS |
| 9 | Token lifetime | Short-lived JWT | 30 minutes, no refresh, no revocation |
| 10 | Payment replay | n/a | Identical replay returns 201 with the original receipts (not 200) |
| 11 | Search combinations | name, number or number plus DOB | Exactly one of number or name; name+DOB and DOB alone are 400; name is a case-insensitive substring within own policies |
| 12 | Start date | Validate date ordering | Only `start >= DOB` and year at most 9999 |
| 13 | Integration tests | Testcontainers against real PostgreSQL | **Resolved without Testcontainers:** `PostgresIntegrationTest` against an environment-supplied disposable PostgreSQL; CI acceptance job also runs the HTTP script |
| 14 | Secret hygiene | No secrets in the repo | **Partly resolved:** literals removed from `SETUP_COMPLETE.md`; values still need rotation |
| 15 | Inactive customer | n/a | `GET /me` returns 401; `lockActive` endpoints 404; `GET .../payments` and `/recommendations*` do not check `active` |

## Upgrade and operations notes

- Requires Java 21, Node 22.12+ and PostgreSQL; Flyway creates the schema; `ddl-auto=validate`.
- `JWT_KEY` (Base64, at least 32 bytes) is mandatory; the application does not start without it.
- For recommendations set `AWS_REGION` and `BEDROCK_MODEL_ID` and supply AWS credentials through the default chain; never put keys in files.
- Local containers: `.\scripts\stack.ps1 up` (needs Docker; `DB_PASSWORD` and `JWT_KEY` from `.env`); `down` keeps the `healthdekho_pgdata` volume. The backend also sets `server.shutdown=graceful` with a 20 s phase timeout.
- Do not enable the `demo` profile on a production database.
- See [backlog.md](backlog.md) for what comes next and [ci-cd.md](ci-cd.md) for the (not yet executed on GitHub) pipeline.
