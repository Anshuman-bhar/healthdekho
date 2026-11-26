# Test Report

> **Provenance:** results below were produced by actually running the commands on **2026-11-24** (local Windows machine, time zone +05:30). Rows 6-12 are the **latest runs (17:00-18:30 +05:30)**, made after the Spring Data JPA conversion and the containerization; rows 1-5 are the earlier post-Bedrock runs (15:4x to 15:5x), kept for provenance and superseded for counts and coverage by rows 6-8 and 11. An even earlier run at 15:10 (backend 27 tests, OpenAI-era, no database tests) is also superseded. Counts come from the real output as reported by the author of the runs. Anything not run is stated as not run. The CI workflow has **not** run on GitHub (the folder is not a git repository and has no remote).

## Commands and results

| # | Command (working directory) | When | Result | Counts |
| --- | --- | --- | --- | --- |
| 1 | `mvn -B -ntp verify` (`backend/`), no AI opt-in | 2026-11-24, 15:4x to 15:5x +05:30 | Success | **44 run, 0 failures, 1 skipped** (`BedrockLiveSmokeTest`, opt-in) (superseded by rows 6-7) |
| 2 | Same, with opt-ins: `RUN_AI_SMOKE=true`, `AWS_REGION`, `BEDROCK_MODEL_ID` and a real PostgreSQL 18 via `TEST_DB_URL`/`TEST_DB_USER`/`TEST_DB_PASSWORD` | same window | Success | **44 run, 0 failures, 0 skipped** (superseded by row 6) |
| 3 | `npm test` (`frontend/`; `vitest run`) | same window | Passed | 6 passed |
| 4 | `npm run build` (`frontend/`; `vite build`) | same window | Succeeded | build OK |
| 5 | `node tests/demo-acceptance.mjs` with `TEST_EXPECT_AI=true` against the built jar (`demo` profile) on a **fresh disposable PostgreSQL 18** with **live Amazon Bedrock** (`apac.amazon.nova-lite-v1:0`, `ap-south-1`) | same window | **PASS** | Includes: Meera requests a `SAVINGS`/120-month recommendation, every item is an open catalog product, the first is registered from its recommendation item, `selected` is set |
| 6 | `mvn verify` (`backend/`) with opt-ins: `TEST_DB_URL` (container PostgreSQL 18, disposable database) and `RUN_AI_SMOKE` (live Bedrock) | 2026-11-24, 17:00-18:30 +05:30 | Success | **46 run, 0 failures, 0 skipped**: `BedrockAdapterTest` 4, `BedrockLiveSmokeTest` 1, `RecommendationServiceTest` 21, `RecommendationStoreIntegrationTest` 2, `RulesTest` 11, `PostgresIntegrationTest` 7 |
| 7 | Same without the opt-in variables | same window | Success | **46 run, 0 failures, 9 skipped** (the live smoke test and the 9 database tests) |
| 8 | JaCoCo report of row 6 (`backend/target/site/jacoco`) | same window | Produced | **90.4% instruction, 77.5% branch** |
| 9 | `npm run test:coverage` (`frontend/`) | same window | Passed | 6 passed; **82.4% statements, 84.2% branches** |
| 10 | `node tests/demo-acceptance.mjs` (`TEST_EXPECT_AI=true`), `tests/container-smoke.mjs` and `tests/e2e/container-ui-check.mjs` (browser through nginx) against a **throwaway container stack** (`docker compose -p hdtest`, ports 8082/5434, removed with `down -v`) | same window | **PASS** (all three) | Browser check: no CSP, console or API errors. Live Bedrock recommendation, registration from it and a 500.00 payment worked in the containers |
| 11 | `node tests/container-readonly-check.mjs` against the **main stack** (frontend on 8081) | same window | **PASS** | Read-only |
| 12 | `.\scripts\stack.ps1 up`, then `down` (without `-v`) and `up` again | same window | Healthy | 3 containers healthy; Flyway applied V1, V2, V10, V11; data kept (6 policies, 8 payments) |

Notes: `PostgresIntegrationTest` and `RecommendationStoreIntegrationTest` are skipped by design when `TEST_DB_URL` is unset (9 skipped tests in row 7). The exact environment of row 1 was not recorded. Running the JVM on Windows against the **container** PostgreSQL fails with `invalid value for parameter TimeZone Asia/Calcutta` unless `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Kolkata` is set; the containers run UTC and are unaffected. The 15:10 environment (Apache Maven 3.9.16, OpenJDK 21.0.9, Node v24.19.0, npm 11.17.0, vitest v3.2.7, vite v7.3.8) is the last recorded set of tool versions; the project targets Node 22.12+ and CI is configured for Node 22. The main stack's database is a clone of the native PostgreSQL data made with a read-only `pg_dump`/`pg_restore`; the writing tests ran only on the throwaway stack.

### Backend breakdown (`mvn -B -ntp verify`)

| Test class | Tests | What it covers | Network or database |
| --- | --- | --- | --- |
| `ai.BedrockAdapterTest` | 4 | Converse request carries the configured model, limits and only the safe context; Markdown fence stripped; AWS failures surface as runtime exceptions; unconfigured provider fails closed | Stubbed `BedrockRuntimeClient`, no network |
| `ai.BedrockLiveSmokeTest` | 1 | One live synthetic ranking through strict validation | **Opt-in** (`RUN_AI_SMOKE=true`, `AWS_REGION`, `BEDROCK_MODEL_ID`); bills a few tokens; never part of CI |
| `ai.RecommendationServiceTest` | 21 | Context sent and audited, drop-and-renumber, rationale number grounding, daily limit 429, `EMPTY`, provider failure, 13 parameterised invalid-output cases, false reason claim, future DOB | Mocked store and model |
| `core.RulesTest` | 11 | Schedule, frequency, anchored due dates, age limits, indivisible terms, once-only fee and fee-first allocation, rounding, payment fingerprint | None |
| `PostgresIntegrationTest` | 7 | Flyway history (no failed migration); 401s; seeded sample (`HDP-2026-0001`, 240 installments, `300000.00`, `1750.00`) and ownership isolation; DB-level `one_active_contract` rejection; immutable payments trigger; registration, duplicate 409, idempotent partial payments, overpayment 409, search, full settlement; provider-unconfigured gives 503 and a `PROVIDER_FAILURE` audit row | **Real PostgreSQL 18** from env (`TEST_DB_URL`, `TEST_DB_USER`, `TEST_DB_PASSWORD`), disposable database required; Testcontainers is not used |
| `ai.RecommendationStoreIntegrationTest` | 2 | Spring Data JPA persistence of recommendations: candidates exclude held products; persisted items (premium `18000.00`); selection allowed once (second selection 409); owner isolation (another customer cannot read the result or claim the item); `STALE` outcome recorded with no items; daily request count | **Real PostgreSQL 18** from env (`TEST_DB_URL`), disposable database required |
| **Total** | **46** | | |

### Coverage (JaCoCo)

Report: `backend/target/site/jacoco/index.html` (CSV `jacoco.csv`), produced by `verify`, measured with the integration database (run of 2026-11-24 17:57, after the Spring Data JPA conversion). **Total instruction coverage 90.4%, branch 77.5%** (the earlier run measured 84.6% and 73.3%; its by-package figures are no longer current and were dropped). **Frontend** (`npm run test:coverage`): **82.4% statements, 84.2% branches**. Coverage percentages measure executed code, not correctness; the uncovered areas include several validation branches.

### Frontend breakdown (`npm test`)

One file, `src/portal.test.jsx`, 6 tests passed: protects routes and handles rejected credentials; opens catalog, previews a registration and confirms the issued number; shows recommendation unavailability without fabricating products; links recommended products to registration with the source item; searches by number and DOB and handles an empty page; retries an unconfirmed partial payment using the same key and amount.

## Not run (stated plainly)

| Item | State |
| --- | --- |
| `.github/workflows/ci.yml` | **Defined, not executed on GitHub Actions.** It now has a PostgreSQL service on the backend job, sets `TEST_DB_*`, and uploads `jacoco-report` and `backend-jar`; no run has happened (see [ci-cd.md](ci-cd.md)). |
| Docker images and the Compose stack | **Built and run locally** (rows 10-12). Not run in CI: the `containers` job of `ci.yml` has never executed. |
| Any AWS deployment | None. Bedrock was called from a developer machine and from a local container only. |
| Frontend coverage | Reported (row 9); not collected in CI. |
| Browser (manual) walkthrough and screenshots | The 12 raw screenshots were captured automatically before the JPA and container changes; none is annotated; EV-07 to EV-14 are still to capture. See [../evidence/evidence-index.md](../evidence/evidence-index.md). |
| Tests of candidate SQL edge cases, snapshot rollback, `ACTIVE` to `MATURED` transition | No test. (`STALE` recording and one-time selection 409 are now tested by `RecommendationStoreIntegrationTest`.) |
| Acceptance script as a repeatable CI result | Executed locally on 2026-11-24 (PASS, also against the container stack); the CI `acceptance` job has not run. |

## Coverage legend

- **Automated-unit**: automated test in `mvn verify` / `npm test` that ran and passed.
- **Automated-integration**: `PostgresIntegrationTest` and `RecommendationStoreIntegrationTest`; ran and passed on 2026-11-24 against a real PostgreSQL 18 supplied by `TEST_DB_URL` (skipped when it is unset).
- **Automated-API-needs-DB**: assertion in `tests/demo-acceptance.mjs`; needs a freshly seeded disposable demo database and the built backend. **Executed once on 2026-11-24 (PASS, with live Bedrock)**; not executed by CI yet.
- **Manual-browser**: only checkable by following the README walkthrough in a browser (no automated test).
- **Not covered**: no test and no scripted check found; verified only by reading code.

A requirement can have more than one tag.

## FR to test mapping

Tests are named as `class.method` (backend, `backend/src/test/java/com/healthdekho/...`), `portal.test.jsx` "title" (frontend, `frontend/src/portal.test.jsx`) or `demo-acceptance.mjs` with the asserted line (`tests/demo-acceptance.mjs`).

### FR-1 Authentication, dashboard and available products

| Requirement | Test(s) and file | Coverage |
| --- | --- | --- |
| FR-1.1 Customer login | `PostgresIntegrationTest.invalidCredentialsAreRejectedAndProtectedRoutesNeedAToken` (wrong password gives 401); `portal.test.jsx` "protects routes and handles rejected credentials..." (client shows a generic message); `demo-acceptance.mjs` invalid password returns 401. BCrypt/400 rules and email normalisation have no dedicated test. | Automated-integration; Automated-unit (client); Automated-API-needs-DB (401); server 400 rules **Not covered** |
| FR-1.2 Token and session | `PostgresIntegrationTest` (`/policies` without token returns 401; tokens issued by login are accepted); `portal.test.jsx` "opens catalog..." (session-expired message); `demo-acceptance.mjs` `/policies` without token returns 401. Claim details, expiry and `JWT_KEY` startup refusal have no test. | Automated-integration; Automated-unit (client); Automated-API-needs-DB; claims/expiry/startup **Not covered** |
| FR-1.3 Current profile | `demo-acceptance.mjs` `/me` returns "Rohan Verma". Inactive-account 401 untested. | Automated-API-needs-DB |
| FR-1.4 Dashboard of own Policies | `PostgresIntegrationTest.seededPolicyMatchesAssessmentSampleAndIsIsolatedFromOtherCustomers` (`HDP-2026-0001`, maturity `2046-11-19`, `300000.00`, `1750.00`); `demo-acceptance.mjs`; `portal.test.jsx` "opens catalog..." (empty state text). `MATURED` classification untested. | Automated-integration; Automated-unit (empty state); Automated-API-needs-DB; Manual-browser |
| FR-1.5 Available Products | `demo-acceptance.mjs` product 201 absent for Aarav; `portal.test.jsx` "opens catalog..." (list and Register link). | Automated-unit (list only); Automated-API-needs-DB (exclusion); Manual-browser |
| FR-1.6 Ownership isolation | `PostgresIntegrationTest` (Rohan reading Aarav's policy returns 404); `demo-acceptance.mjs` same plus Aarav reading recommendation 6002 returns 404. Payment/installment 404s untested. | Automated-integration (partial); Automated-API-needs-DB (partial); Manual-browser |

### FR-2 AI recommendations

| Requirement | Test(s) and file | Coverage |
| --- | --- | --- |
| FR-2.1 Request recommendations | `RecommendationServiceTest.rejectsFutureDobBeforeProviderOrDatabase`, `RecommendationServiceTest.dailyLimitStopsBillableCallsBeforeProvider` (429 before any provider call); `demo-acceptance.mjs` with `TEST_EXPECT_AI=true` posts a live request and gets 201. Other input bounds untested. | Automated-unit; Automated-API-needs-DB (live Bedrock, executed); remaining bounds **Not covered** |
| FR-2.2 Candidate filtering | `RecommendationServiceTest.emptySkipsProvider` (no candidates means no provider call, `EMPTY`); `demo-acceptance.mjs` live items must all be open catalog products. Candidate SQL (age range, active holding) has no direct test. | Automated-unit (service level); Automated-API-needs-DB (partial); SQL edge cases **Not covered** |
| FR-2.3 Privacy-limited context | `RecommendationServiceTest.sendsOnlyCatalogAndControlledPreferences_andAuditsExactlyThatContext` (exact JSON including `ageBand`, audited identically); `BedrockAdapterTest.sendsConverseRequestWithConfiguredModelLimitsAndOnlyTheSafeContext` | Automated-unit |
| FR-2.4 Validated results | `RecommendationServiceTest.invalidResponsesAuditedButNeverSavedAsOffers` (13 parameterised cases), `rejectsFactuallyFalseRationale`, `dropsAnItemWithAFalseClaimButKeepsVerifiedOnes`, `acceptsRationaleThatQuotesAGivenTermButRejectsInventedNumbers`; `RecommendationStoreIntegrationTest.countsRecentRequestsAndRecordsStaleWithoutItems` (an item missing from the catalog is recorded as `STALE` with no items, against real PostgreSQL). | Automated-unit; Automated-integration (STALE recording) |
| FR-2.5 Provider failure | `RecommendationServiceTest.providerFailureNeverReturnsStaticOffersOrErrorBody`; `BedrockAdapterTest` (AWS failures surface as exceptions; unconfigured provider fails closed); `PostgresIntegrationTest.recommendationWithoutProviderFailsClosedWithAnAuditRow` (503 plus audit row against real PostgreSQL); `portal.test.jsx` "shows recommendation unavailability without fabricating products". | Automated-unit; Automated-integration; Manual-browser (README step: provider unavailable) |
| FR-2.6 Saved results and selection | `portal.test.jsx` "links recommended products to registration with the source item"; `demo-acceptance.mjs` reads recommendation 6002, registers with the item, asserts `selected` true, Aarav gets 404; with `TEST_EXPECT_AI=true` also registers from a live Bedrock item; `RecommendationStoreIntegrationTest.candidatesExcludeHeldProductsAndPersistedItemsCanBeSelectedOnceByTheOwnerOnly` (persisted items, selection once with a second attempt giving 409, owner isolation, against real PostgreSQL). | Automated-unit (link only); Automated-integration; Automated-API-needs-DB (executed) |
| FR-2.7 Amazon Bedrock | **Implemented 2026-11-24.** `BedrockAdapterTest` (4, no network); `BedrockLiveSmokeTest` (opt-in, executed with opt-in); live acceptance run PASS with `apac.amazon.nova-lite-v1:0` in `ap-south-1`. Not deployed to AWS; no role-based (task role) credential test. | Automated-unit; Automated-API-needs-DB (live, executed once); AWS deployment **Not covered** |

### FR-3 Registration and schedule

| Requirement | Test(s) and file | Coverage |
| --- | --- | --- |
| FR-3.1 Registration preview | `RulesTest.acceptanceSchedule`; `portal.test.jsx` "opens catalog, previews a registration and confirms the issued number"; `demo-acceptance.mjs` preview total `18000.00`. | Automated-unit; Automated-API-needs-DB; Manual-browser |
| FR-3.2 Eligibility and term validation | `RulesTest.bothAgeLimitsAreInclusive`, `RulesTest.rejectIndivisibleContract`. Product missing/inactive 404 and year-over-9999 untested. | Automated-unit (core rules); remainder **Not covered** |
| FR-3.3 Schedule calculation | `RulesTest.acceptanceSchedule` (240, `300000.00`, `2046-11-19`), `RulesTest.frequency` (4 cases), `RulesTest.datesRemainAnchoredAtOriginalStart`; `demo-acceptance.mjs` 240 installments. | Automated-unit; Automated-API-needs-DB |
| FR-3.4 Atomic registration | `PostgresIntegrationTest.registrationPaymentsAndSearchBehaveAsSpecifiedAgainstPostgres` (201, `totalBasePremium` `18000.00`, one installment); `portal.test.jsx` "opens catalog..." (confirmation shows number); `demo-acceptance.mjs` creates the policy (201) and later reads it. Transaction rollback and snapshot untested. | Automated-integration; Automated-unit (UI only); Automated-API-needs-DB; rollback **Not covered** |
| FR-3.5 One active Policy | `PostgresIntegrationTest` (second registration returns 409; `databaseItselfRejectsASecondActivePolicyForTheSameCustomerAndProduct` shows the partial unique index `one_active_contract` rejects it in the database); `demo-acceptance.mjs` concurrent registration expects statuses `[201, 409]`. | Automated-integration; Automated-API-needs-DB |
| FR-3.6 Coverage lifecycle | `PostgresIntegrationTest` and `demo-acceptance.mjs`: fully settled policy remains `ACTIVE`. `ACTIVE` to `MATURED` transition untested. | Automated-integration (partial); Automated-API-needs-DB (partial); transition **Not covered** |

### FR-4 Premium payments

| Requirement | Test(s) and file | Coverage |
| --- | --- | --- |
| FR-4.1 Summary and schedule | `RulesTest.feeIsAssessedOnlyOnceAfterGraceAndPaidFirst` (status assertions); `PostgresIntegrationTest` (240 installments, `principalPaid` `1750.00`, settled policy `totalOutstanding` `0.00`, `paymentStatus` `PAID`); `demo-acceptance.mjs` same values. | Automated-unit (status rule); Automated-integration; Automated-API-needs-DB |
| FR-4.2 One-time Penalty | `RulesTest.feeIsAssessedOnlyOnceAfterGraceAndPaidFirst` (0.00 on Grace End, 75.00 after, 825.00 outstanding), `RulesTest.rejectNonpositiveAndRoundHalfUp` (10.01). DB CHECK constraints untested. | Automated-unit |
| FR-4.3 Post payments with allocation | `RulesTest.feeIsAssessedOnlyOnceAfterGraceAndPaidFirst` (fee first, overpayment rejected), `RulesTest.rejectNonpositiveAndRoundHalfUp`; `portal.test.jsx` "retries an unconfirmed partial payment..." (form); `PostgresIntegrationTest` (500.00 partial payment, overpayment 409, 17,500.00 settlement); `demo-acceptance.mjs` 500.00 then 17,500.00 payments. Request-shape limits untested. | Automated-unit; Automated-integration; Automated-API-needs-DB; Manual-browser |
| FR-4.4 Idempotent retries | `RulesTest.canonicalPaymentIdentityIncludesPolicyAndMethodButNormalizesDecimalScale`; `portal.test.jsx` "retries an unconfirmed partial payment using the same key and amount"; `PostgresIntegrationTest` (same key and payload returns the same receipt reference, changed amount returns 409); `demo-acceptance.mjs` concurrent same-key posts return equal references, changed amount returns 409. | Automated-unit (fingerprint, client key reuse); Automated-integration; Automated-API-needs-DB |
| FR-4.5 Receipts and history | `PostgresIntegrationTest.postedPaymentsAreImmutableInTheDatabase` (delete is rejected by the trigger); `demo-acceptance.mjs` history length 1 after retries. | Automated-integration; Automated-API-needs-DB |

### FR-5 Customer-scoped search

| Requirement | Test(s) and file | Coverage |
| --- | --- | --- |
| FR-5.1 Search criteria | `PostgresIntegrationTest` (number plus DOB, name `rohan` returns 1, `dob` alone returns 400); `portal.test.jsx` "searches by number and DOB and handles an empty page"; `demo-acceptance.mjs` same server cases. | Automated-integration; Automated-unit (client request); Automated-API-needs-DB |
| FR-5.2 Customer scoping | `demo-acceptance.mjs` Rohan searching Aarav's number returns `totalElements` 0. | Automated-API-needs-DB; Manual-browser (README step) |
| FR-5.3 Paging and ordering | `portal.test.jsx` empty page "No matching policies found." and page/size parameters. Size bounds and order untested. | Automated-unit (client); server bounds **Not covered** |
| FR-5.4 Result fields and totals | `PostgresIntegrationTest` and `demo-acceptance.mjs`: `principalRemaining` `17500.00`. | Automated-integration; Automated-API-needs-DB; Manual-browser |

## Summary

| Coverage | FR sub-requirements with this as their strongest executed evidence |
| --- | --- |
| Executed Automated-unit (core rule or validation logic) | FR-2.3, FR-2.4, FR-3.1 to FR-3.3 (rules), FR-4.2 |
| Executed Automated-integration against real PostgreSQL | FR-1.1, FR-1.2, FR-1.4, FR-1.6, FR-2.5, FR-3.4 to FR-3.6, FR-4.1, FR-4.3 to FR-4.5, FR-5.1, FR-5.4 |
| Executed only through the single local `demo-acceptance.mjs` run (not in `mvn verify`, not yet in CI) | FR-1.3, FR-1.5, FR-2.2 (live items from catalog), FR-2.6, FR-2.7 (live Bedrock), FR-5.2 |
| Executed only at client or service level | FR-2.1, FR-5.3 (server bounds not covered) |
| Not covered | `MATURED` transition, JWT claims/expiry, snapshot rollback, AWS deployment |

Every FR sub-requirement now has at least one executed automated test, so the literal reading of PRD success metric SM-6 is met for the local runs of 2026-11-24. Several rows are partial (listed above), the HTTP acceptance script has been executed once locally, and **CI has not run**; do not read SM-6 as evidence of CI-enforced coverage.
