# Test Report

> **Provenance:** results below were produced by actually running the commands on **2026-11-24** (local Windows machine, time zone +05:30). Rows 6-12 are the **latest runs (17:00-18:30 +05:30)**, made after the Spring Data JPA conversion and the containerization; rows 1-5 are the earlier post-Bedrock runs (15:4x to 15:5x), kept for provenance and superseded for counts and coverage by rows 6-8 and 11. An even earlier run at 15:10 (backend 27 tests, OpenAI-era, no database tests) is also superseded. Rows 13-14 were run later, on **2026-11-27**, with no database, and supersede the backend counts and coverage of rows 6-8 for the database-free build (rows 6-8 remain the record of the run against real PostgreSQL and live Bedrock; the integration tests were not re-run in rows 13-14, so no combined figure is claimed). Counts come from the real output as reported by the author of the runs. Anything not run is stated as not run. The CI workflow has **not** run on GitHub (the folder is not a git repository and has no remote).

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
| 13 | `mvn -B -ntp -o verify` (`backend/`), **no** `TEST_DB_*` and no AI opt-in (no Docker, no network); after adding database-free unit and slice tests | 2026-11-27, 14:4x +05:30 | Success | **199 run, 0 failures, 10 skipped** (the live smoke test, 2 `RecommendationStoreIntegrationTest` and 7 `PostgresIntegrationTest` tests, all opt-in) |
| 14 | JaCoCo report of row 13 (`backend/target/site/jacoco`) | same | Produced | **98.8% instruction, 97.9% line (420/429), 99.5% branch (221/222)** with no database. The same command before the new tests (row 7 setup, 46 run, 10 skipped) gave 34% instruction, 48% branch (EVIDENCE-TEST-COVERAGE-01) |

Notes: `PostgresIntegrationTest` and `RecommendationStoreIntegrationTest` are skipped by design when `TEST_DB_URL` is unset (9 skipped tests in row 7). The exact environment of row 1 was not recorded. Running the JVM on Windows against the **container** PostgreSQL fails with `invalid value for parameter TimeZone Asia/Calcutta` unless `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Kolkata` is set; the containers run UTC and are unaffected. The 15:10 environment (Apache Maven 3.9.16, OpenJDK 21.0.9, Node v24.19.0, npm 11.17.0, vitest v3.2.7, vite v7.3.8) is the last recorded set of tool versions; the project targets Node 22.12+ and CI is configured for Node 22. The main stack's database is a clone of the native PostgreSQL data made with a read-only `pg_dump`/`pg_restore`; the writing tests ran only on the throwaway stack.

### Backend breakdown (`mvn -B -ntp verify`)

| Test class | Tests | What it covers | Network or database |
| --- | --- | --- | --- |
| `ai.BedrockAdapterTest` | 4 | Converse request carries the configured model, limits and only the safe context; Markdown fence stripped; AWS failures surface as runtime exceptions; unconfigured provider fails closed | Stubbed `BedrockRuntimeClient`, no network |
| `ai.BedrockLiveSmokeTest` | 1 | One live synthetic ranking through strict validation | **Opt-in** (`RUN_AI_SMOKE=true`, `AWS_REGION`, `BEDROCK_MODEL_ID`); bills a few tokens; never part of CI |
| `ai.RecommendationServiceTest` | 24 | Context sent and audited, drop-and-renumber, rationale number grounding, daily limit 429, `EMPTY`, provider failure, 13 parameterised invalid-output cases, false reason claim, future and implausibly old DOB, `STALE` becomes 409, unconfigured deployment label, result read-through | Mocked store and model |
| `ai.RankingTest` | 48 | Age bands, local goal matching, strict validator (structure, ranks, duplicate keys, trailing JSON, reason enum, suitability), reason claims checked against facts, rationale shape, promissory words, grounded numbers (months and whole years) | None |
| `ai.RecommendationStoreTest` | 9 | Candidate mapping, `STALE` when a chosen product left the catalog, audit-only outcomes, unreadable context refused, owner-only result, single selection (404 vs 409) | Mocked Spring Data repositories |
| `ai.RecommendationControllerTest` | 8 | 201 and `Location`, optional fields, `type`/term/goals bounds give 400 before the service, result lookup for the token subject | Standalone MockMvc, mocked service |
| `ai.RecommendationProviderTest` | 8 | Incomplete region/model fails closed, complete configuration builds without calling AWS, Markdown fence handling | None (no AWS call) |
| `core.RulesTest` | 21 | Schedule, frequency, anchored due dates, age limits, indivisible terms, once-only fee and fee-first allocation, rounding, payment fingerprint, status precedence, invalid dates and terms, overpayment 409, money never rounds silently | None |
| `core.LedgerServiceTest` | 18 | 10% fee in summaries and schedule, payment status, fee-first posting across installments, idempotency key format and length, replay returns original receipts, changed payload 409, repeated installment 400, missing rows 404, overpayment 409, ownership 404 | Mocked repositories |
| `core.PolicyServiceTest` | 20 | Owner lock and maturity sync before reads, preview, product missing/inactive 404, held product 409, entry age 400, registration (schedule, frequency, recommendation consumed in order, issued `MATURED` when elapsed), search criteria and paging rules | Mocked repositories |
| `core.PolicyControllerTest` | 14 | Token subject is the owner, search defaults (page 0, size 20), 201 on create and pay, `Idempotency-Key` required, bean validation of registration and payment bodies | Standalone MockMvc, mocked services |
| `identity.IdentityServiceTest` | 3 | Token issuer, audience, subject and 30 minute life; email normalised; wrong password, unknown email and inactive account all 401; profile for active customer only | Real BCrypt and JWT signing; mocked repository |
| `identity.SecurityConfigurationTest` | 5 | Key under 32 bytes or invalid Base64 refused; decoder rejects wrong issuer, audience, missing audience, expiry and foreign signature; salted BCrypt; CORS only for the configured origin on `/api/**` | None |
| `identity.SecurityFilterChainTest` | 5 | Real filter chain: login public and `no-store`, invalid login bodies 400, `/me` needs a valid token, health probe public, other actuator routes 401, CORS preflight allowed/denied | `@WebMvcTest` slice, mocked service |
| `HealthDekhoApplicationTest` | 2 | Business clock zone; unknown zone fails startup | None |
| `PostgresIntegrationTest` | 7 | Flyway history (no failed migration); 401s; seeded sample (`HDP-2026-0001`, 240 installments, `300000.00`, `1750.00`) and ownership isolation; DB-level `one_active_contract` rejection; immutable payments trigger; registration, duplicate 409, idempotent partial payments, overpayment 409, search, full settlement; provider-unconfigured gives 503 and a `PROVIDER_FAILURE` audit row | **Real PostgreSQL 18** from env (`TEST_DB_URL`, `TEST_DB_USER`, `TEST_DB_PASSWORD`), disposable database required; Testcontainers is not used |
| `ai.RecommendationStoreIntegrationTest` | 2 | Spring Data JPA persistence of recommendations: candidates exclude held products; persisted items (premium `18000.00`); selection allowed once (second selection 409); owner isolation (another customer cannot read the result or claim the item); `STALE` outcome recorded with no items; daily request count | **Real PostgreSQL 18** from env (`TEST_DB_URL`), disposable database required |
| **Total** | **199** (row 13: the 46 of rows 6-7 plus 153 new database-free tests) | 10 skipped without opt-ins | |

### Coverage (JaCoCo)

Report: `backend/target/site/jacoco/index.html` (CSV `jacoco.csv`), produced by `verify`. **Database-free run of 2026-11-27 (row 14): 98.8% instruction, 97.9% line, 99.5% branch.** The earlier run against real PostgreSQL (2026-11-24 17:57, row 8) measured 90.4% instruction and 77.5% branch before these tests existed. **Frontend** (`npm run test:coverage`): **82.4% statements, 84.2% branches**. Coverage percentages measure executed code, not correctness: unit tests with mocked repositories do not exercise the JPQL/SQL, Flyway migrations or database constraints (see Known gaps).

| Package | Line | Branch |
| --- | --- | --- |
| `com.healthdekho.core` | 98.5% (196/199) | 100% (105/105) |
| `com.healthdekho.ai` | 97.7% (172/176) | 99.1% (106/107) |
| `com.healthdekho.identity` | 100% (50/50) | 100% (10/10) |
| `com.healthdekho` | 50.0% (2/4) | n/a |
| **Total** | **97.9% (420/429)** | **99.5% (221/222)** |

#### Coverage notes

Measured by `mvn -B -ntp -o verify` in `backend/` on 2026-11-27 with no database, no AWS and no network (row 13). The figures are reproducible without any opt-in.

| Item | Result |
| --- | --- |
| Line coverage | **97.9%** overall (420/429). Service classes `LedgerService`, `PolicyService`, `IdentityService`, `RecommendationService`, `RecommendationStore`: **99.5%** (201/202). Recommended: service line coverage at least 80%. **Met.** |
| Branch coverage | **99.5%** overall (221/222). Critical classes (the five services plus `Rules`, `Ranking`, `Installment`): **99.5%** (201/202); `Rules`, `PolicyService`, `LedgerService`, `IdentityService`, `RecommendationService`, `RecommendationStore` and `SecurityConfiguration` are at 100%. Recommended: critical branch coverage at least 75%. **Met.** |
| Critical rules traced | Each mandatory rule maps to at least one executed test; the table below lists them. Four rules are enforced in SQL and traced to database-gated tests that are **skipped without `TEST_DB_URL`**, and one (the `ACTIVE` to `MATURED` bulk update) has no test at all, so "100% traced and executed in the database-free run" is **not fully met**. |
| Excluded packages and reason | **None.** `pom.xml` has no JaCoCo exclusions; all 50 classes are measured. |
| Known gaps and remediation | See the list after the table. |

| Mandatory rule | Source | Executed tests (database-free unless noted) |
| --- | --- | --- |
| One-time 10% penalty after grace, rounded half up | ADR-003, FR-4.2 | `RulesTest.feeIsAssessedOnlyOnceAfterGraceAndPaidFirst`, `rejectNonpositiveAndRoundHalfUp`, `feeIsNotAssessedWhenNothingIsOwedOrWhileWithinGrace`; `LedgerServiceTest.summaryReportsOverdueWithTenPercentFeeAndTotals`, `scheduleAssessesFeeAndReportsEachInstallmentStatus` |
| Fee-first allocation; overpayment 409; non-positive 400 | ADR-003, FR-4.3 | `RulesTest` (same plus `overpaymentIsAConflictAndMoneyRefusesToRound`); `LedgerServiceTest.postAppliesFeeFirstAcrossInstallmentsAndRecordsEachPayment`, `overpaymentIsAConflictAndNonPositiveAmountsAreRejected`; `PolicyControllerTest.invalidPaymentBatchesNeverReachTheLedger` |
| Idempotent payments (key format, replay, changed payload) | ADR-004, FR-4.4 | `LedgerServiceTest.malformedIdempotencyKeysAreRejectedBeforeAnyDatabaseAccess`, `keyLengthLimitIsOneHundredTwentyEightInclusive`, `retryWithSameKeyAndSamePaymentReturnsTheOriginalReceiptsWithoutPostingAgain`, `reusingAKeyForADifferentPaymentIsAConflict`; `RulesTest.canonicalPaymentIdentityIncludesPolicyAndMethodButNormalizesDecimalScale`; `PolicyControllerTest.paymentRequiresAnIdempotencyKeyAndPostsTheBatchWithIt` |
| Immutable payment ledger | ADR-004, FR-4.5 | `PostgresIntegrationTest.postedPaymentsAreImmutableInTheDatabase` (**database only**); `Payment` is `@Immutable` |
| One active policy per customer and product | ADR-002, FR-3.5 | `PolicyServiceTest.productMustExistBeActiveAndNotAlreadyHeld` (409); `PostgresIntegrationTest.databaseItselfRejectsASecondActivePolicyForTheSameCustomerAndProduct` (**database only**) |
| Owner isolation (a policy number alone grants nothing) | FR-1.6 | `LedgerServiceTest.scheduleAndHistoryNeverRevealAnotherCustomersPolicy`, `postRejectsRepeatedInstallmentUnknownCustomerForeignPolicyAndMissingRows`; `PolicyServiceTest.listAndDetailReturnOnlyTheCallersPolicies`; `RecommendationStoreTest.resultIsVisibleOnlyToTheCustomerWhoOwnsIt`; the SQL predicates themselves: `PostgresIntegrationTest` (**database only**) |
| Entry age, term and date validation; schedule anchored at the start date | FR-3.1 to FR-3.3 | `RulesTest` (age limits, indivisible term, invalid dates, anchored dates, 240 instalments); `PolicyServiceTest.previewPricesTheScheduleWithoutSavingAnything`, `previewRejectsAnEntryAgeOutsideTheProductLimits`, `registerCreatesPolicyAndMonthlyScheduleAndConsumesTheRecommendation` |
| Search: exactly one of number or name; DOB only with a number; page and size bounds | FR-5.1, FR-5.3 | `PolicyServiceTest.invalidSearchCriteriaAndPaginationAreRejectedBeforeAnyLookup`, `searchCriteriaLongerThanTwoHundredCharactersAreRejected`, `searchPicksTheQueryByCriteriaTrimsInputAndReportsPaging` |
| Stateless JWT: signed, issuer, audience, 30 minute life, 32-byte key, BCrypt, non-enumerating login | ADR-001, FR-1.1 to FR-1.3 | `IdentityServiceTest`, `SecurityConfigurationTest`, `SecurityFilterChainTest` |
| AI context is privacy-limited and audited as sent | FR-2.3 | `RecommendationServiceTest.sendsOnlyCatalogAndControlledPreferences_andAuditsExactlyThatContext`, `RankingTest.contextMatchesGoalsLocallyAndCarriesOnlyCatalogFields` |
| AI output is validated strictly; false claims dropped; fail closed; daily limit | FR-2.4, FR-2.5 | `RankingTest`, `RecommendationServiceTest`, `RecommendationProviderTest`, `RecommendationStoreTest.aChoiceThatLeftTheCatalogMeanwhileIsRecordedAsStaleWithoutItems` |
| A recommendation item can be used once, only by its owner | FR-2.6 | `RecommendationStoreTest.verifyRequiresAnOwnedSuccessItemThatIsNotYetSelected`, `selectMarksTheItemOnceAndDistinguishesMissingFromAlreadyUsed`; `PolicyServiceTest.registrationIsRefusedWhenARecommendationItemDoesNotBelongToTheCaller` |
| Coverage lifecycle (`ACTIVE` to `MATURED`) | FR-3.6 | `PolicyServiceTest.aPolicyWhoseTermAlreadyElapsedIsIssuedAsMatured`; `PolicyServiceTest.everyOwnerScopedReadFirstLocksTheActiveCustomerAndMaturesElapsedPolicies` (the service calls `matureElapsed`). **The `matureElapsed` update itself is not tested.** |

Known gaps and remediation:

- **Repository queries and database rules are not exercised without a database.** The JPQL in the three `core` repositories and `RecommendationRepositories`, the Flyway scripts, the `one_active_contract` index and the immutable-payment trigger run only in `PostgresIntegrationTest` and `RecommendationStoreIntegrationTest`, which skip unless `TEST_DB_URL` is set. Remediation: CI already sets `TEST_DB_*` (see [ci-cd.md](ci-cd.md)); run `mvn verify` with a disposable database to include them. Their combined coverage with the new tests was not measured.
- **`CustomerPolicyRepository.matureElapsed` (`ACTIVE` to `MATURED`) has no test.** Remediation: add an integration test that inserts an elapsed `ACTIVE` policy, reads `/api/v1/policies`, and asserts `MATURED`.
- **Search ordering and the case-insensitive name match** (SQL) are untested. Remediation: the same integration test class.
- **Nine lines remain uncovered, all by design:** `HealthDekhoApplication.main` (2 lines; starts the whole application), the `protected` no-arg JPA constructors of `CustomerPolicy`, `Installment`, `RecommendationRequest`, `RecommendationItem` and `HeldPolicy` (5 lines), and the `NoSuchAlgorithmException` handler for SHA-256 in `LedgerService.fingerprint` plus the `JsonProcessingException` handler in `Ranking.serialize` (2 lines, unreachable). The one missed branch is the defensive `root == null` check in `Ranking.validate`, which Jackson never triggers (it returns a missing node).
- **No coverage gate in the build.** JaCoCo only reports; nothing fails the build below the recommended thresholds. Remediation (optional): add a `check` execution to `jacoco-maven-plugin` with line 0.80 and branch 0.75 minimums.
- The new controller and filter-chain tests use standalone MockMvc and a `@WebMvcTest` slice; they do not run Flyway, JPA or Bedrock.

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
| FR-1.1 Customer login | `PostgresIntegrationTest.invalidCredentialsAreRejectedAndProtectedRoutesNeedAToken` (wrong password gives 401); `portal.test.jsx` "protects routes and handles rejected credentials..." (client shows a generic message); `demo-acceptance.mjs` invalid password returns 401. `IdentityServiceTest.wrongPasswordUnknownEmailAndInactiveAccountsAreIndistinguishable` (identical 401 for wrong password, unknown email and inactive account), `IdentityServiceTest.loginIssuesAShortLivedToken...` (email stripped and lower-cased), `SecurityConfigurationTest.passwordsAreHashedWithSaltedBcrypt`, `SecurityFilterChainTest.loginIsPublicAndNeverCached` and `invalidLoginPayloadsAreRejectedBeforeTheService` (400 rules, `no-store`). | Automated-unit; Automated-integration; Automated-API-needs-DB (401) |
| FR-1.2 Token and session | `PostgresIntegrationTest` (`/policies` without token returns 401; tokens issued by login are accepted); `portal.test.jsx` "opens catalog..." (session-expired message); `demo-acceptance.mjs` `/policies` without token returns 401. `IdentityServiceTest.loginIssuesAShortLivedToken...` (issuer, audience, subject, 30 minute life), `SecurityConfigurationTest.decoderAcceptsOnlyTokens...` (wrong issuer, wrong or missing audience, expired, foreign signature all rejected), `SecurityConfigurationTest.signingKeyMustDecodeToAtLeastThirtyTwoBytes` (the bean refuses a short key; whole-application startup refusal is not run) and `SecurityFilterChainTest.protectedRoutesNeedAValidTokenFromThisIssuerAndAudience`. | Automated-unit; Automated-integration; Automated-API-needs-DB; application startup refusal **Not covered** |
| FR-1.3 Current profile | `demo-acceptance.mjs` `/me` returns "Rohan Verma". `IdentityServiceTest.profileReturnsTheActiveCustomerOnly` (inactive or unknown account gives 401), `SecurityFilterChainTest` (`/me` JSON fields). | Automated-unit; Automated-API-needs-DB |
| FR-1.4 Dashboard of own Policies | `PostgresIntegrationTest.seededPolicyMatchesAssessmentSampleAndIsIsolatedFromOtherCustomers` (`HDP-2026-0001`, maturity `2046-11-19`, `300000.00`, `1750.00`); `demo-acceptance.mjs`; `portal.test.jsx` "opens catalog..." (empty state text). `MATURED` classification untested. | Automated-integration; Automated-unit (empty state); Automated-API-needs-DB; Manual-browser |
| FR-1.5 Available Products | `demo-acceptance.mjs` product 201 absent for Aarav; `portal.test.jsx` "opens catalog..." (list and Register link). | Automated-unit (list only); Automated-API-needs-DB (exclusion); Manual-browser |
| FR-1.6 Ownership isolation | `PostgresIntegrationTest` (Rohan reading Aarav's policy returns 404); `demo-acceptance.mjs` same plus Aarav reading recommendation 6002 returns 404. `LedgerServiceTest.scheduleAndHistoryNeverRevealAnotherCustomersPolicy` and `postRejectsRepeatedInstallmentUnknownCustomerForeignPolicyAndMissingRows` (installments, history and payments return 404 for a policy the caller does not own), `PolicyServiceTest.listAndDetailReturnOnlyTheCallersPolicies`. The SQL scoping itself is covered only by the database-gated rows. | Automated-unit; Automated-integration; Automated-API-needs-DB; Manual-browser |

### FR-2 AI recommendations

| Requirement | Test(s) and file | Coverage |
| --- | --- | --- |
| FR-2.1 Request recommendations | `RecommendationServiceTest.rejectsFutureDobBeforeProviderOrDatabase`, `RecommendationServiceTest.dailyLimitStopsBillableCallsBeforeProvider` (429 before any provider call); `demo-acceptance.mjs` with `TEST_EXPECT_AI=true` posts a live request and gets 201. `RecommendationControllerTest` (type must be `TERM`, `HEALTH` or `SAVINGS`; term 1 to 1200; goals at most 240 characters, all 400 before the service) and `RecommendationServiceTest.rejectsAnImplausiblyOldDobAndAnUnconfiguredDeploymentIsLabelled`. | Automated-unit; Automated-API-needs-DB (live Bedrock, executed) |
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
| FR-3.2 Eligibility and term validation | `RulesTest.bothAgeLimitsAreInclusive`, `RulesTest.rejectIndivisibleContract`, `RulesTest.previewRejectsMissingOrInconsistentDatesAndNonPositiveTerms` (year over 9999 included), `PolicyServiceTest.productMustExistBeActiveAndNotAlreadyHeld` (missing or inactive product 404), `PolicyServiceTest.previewRejectsAnEntryAgeOutsideTheProductLimits`. | Automated-unit |
| FR-3.3 Schedule calculation | `RulesTest.acceptanceSchedule` (240, `300000.00`, `2046-11-19`), `RulesTest.frequency` (4 cases), `RulesTest.datesRemainAnchoredAtOriginalStart`; `demo-acceptance.mjs` 240 installments. | Automated-unit; Automated-API-needs-DB |
| FR-3.4 Atomic registration | `PostgresIntegrationTest.registrationPaymentsAndSearchBehaveAsSpecifiedAgainstPostgres` (201, `totalBasePremium` `18000.00`, one installment); `portal.test.jsx` "opens catalog..." (confirmation shows number); `demo-acceptance.mjs` creates the policy (201) and later reads it. Transaction rollback and snapshot untested. | Automated-integration; Automated-unit (UI only); Automated-API-needs-DB; rollback **Not covered** |
| FR-3.5 One active Policy | `PostgresIntegrationTest` (second registration returns 409; `databaseItselfRejectsASecondActivePolicyForTheSameCustomerAndProduct` shows the partial unique index `one_active_contract` rejects it in the database); `demo-acceptance.mjs` concurrent registration expects statuses `[201, 409]`. | Automated-integration; Automated-API-needs-DB |
| FR-3.6 Coverage lifecycle | `PostgresIntegrationTest` and `demo-acceptance.mjs`: fully settled policy remains `ACTIVE`. `PolicyServiceTest.aPolicyWhoseTermAlreadyElapsedIsIssuedAsMatured` and `everyOwnerScopedReadFirstLocksTheActiveCustomerAndMaturesElapsedPolicies` (the service calls `matureElapsed` before owner-scoped reads). The `ACTIVE` to `MATURED` update in `CustomerPolicyRepository.matureElapsed` itself is untested. | Automated-unit (partial); Automated-integration (partial); Automated-API-needs-DB (partial); SQL transition **Not covered** |

### FR-4 Premium payments

| Requirement | Test(s) and file | Coverage |
| --- | --- | --- |
| FR-4.1 Summary and schedule | `RulesTest.feeIsAssessedOnlyOnceAfterGraceAndPaidFirst` (status assertions); `PostgresIntegrationTest` (240 installments, `principalPaid` `1750.00`, settled policy `totalOutstanding` `0.00`, `paymentStatus` `PAID`); `demo-acceptance.mjs` same values. | Automated-unit (status rule); Automated-integration; Automated-API-needs-DB |
| FR-4.2 One-time Penalty | `RulesTest.feeIsAssessedOnlyOnceAfterGraceAndPaidFirst` (0.00 on Grace End, 75.00 after, 825.00 outstanding), `RulesTest.rejectNonpositiveAndRoundHalfUp` (10.01), `LedgerServiceTest.summaryReportsOverdueWithTenPercentFeeAndTotals` (150.00 on 1,500.00, assessed once). DB CHECK constraints untested. | Automated-unit |
| FR-4.3 Post payments with allocation | `RulesTest.feeIsAssessedOnlyOnceAfterGraceAndPaidFirst` (fee first, overpayment rejected), `RulesTest.rejectNonpositiveAndRoundHalfUp`; `LedgerServiceTest.postAppliesFeeFirstAcrossInstallmentsAndRecordsEachPayment` (200.00 settles a 150.00 fee then 50.00 principal; one payment row per installment), `overpaymentIsAConflictAndNonPositiveAmountsAreRejected`; `PolicyControllerTest.invalidPaymentBatchesNeverReachTheLedger` (empty items, missing method, amount below 0.01 or with three decimals, bad installment id, unknown method all 400); `portal.test.jsx` "retries an unconfirmed partial payment..." (form); `PostgresIntegrationTest` (500.00 partial payment, overpayment 409, 17,500.00 settlement); `demo-acceptance.mjs` 500.00 then 17,500.00 payments. | Automated-unit; Automated-integration; Automated-API-needs-DB; Manual-browser |
| FR-4.4 Idempotent retries | `RulesTest.canonicalPaymentIdentityIncludesPolicyAndMethodButNormalizesDecimalScale`; `LedgerServiceTest` (key format and 128-character limit, same key and payload returns the original receipts without posting again, changed payload 409); `portal.test.jsx` "retries an unconfirmed partial payment using the same key and amount"; `PostgresIntegrationTest` (same key and payload returns the same receipt reference, changed amount returns 409); `demo-acceptance.mjs` concurrent same-key posts return equal references, changed amount returns 409. | Automated-unit; Automated-integration; Automated-API-needs-DB |
| FR-4.5 Receipts and history | `PostgresIntegrationTest.postedPaymentsAreImmutableInTheDatabase` (delete is rejected by the trigger); `demo-acceptance.mjs` history length 1 after retries. | Automated-integration; Automated-API-needs-DB |

### FR-5 Customer-scoped search

| Requirement | Test(s) and file | Coverage |
| --- | --- | --- |
| FR-5.1 Search criteria | `PostgresIntegrationTest` (number plus DOB, name `rohan` returns 1, `dob` alone returns 400); `portal.test.jsx` "searches by number and DOB and handles an empty page"; `demo-acceptance.mjs` same server cases. | Automated-integration; Automated-unit (client request); Automated-API-needs-DB |
| FR-5.2 Customer scoping | `demo-acceptance.mjs` Rohan searching Aarav's number returns `totalElements` 0. | Automated-API-needs-DB; Manual-browser (README step) |
| FR-5.3 Paging and ordering | `portal.test.jsx` empty page "No matching policies found." and page/size parameters. `PolicyServiceTest.invalidSearchCriteriaAndPaginationAreRejectedBeforeAnyLookup` (page below 0, size below 1 or above 100, offset overflow all 400) and `PolicyControllerTest.searchDefaultsToFirstPageOfTwentyAndPassesCriteriaThrough`. The result ordering is SQL and untested. | Automated-unit; ordering **Not covered** |
| FR-5.4 Result fields and totals | `PostgresIntegrationTest` and `demo-acceptance.mjs`: `principalRemaining` `17500.00`. | Automated-integration; Automated-API-needs-DB; Manual-browser |

## Summary

| Coverage | FR sub-requirements with this as their strongest executed evidence |
| --- | --- |
| Executed Automated-unit (core rule or validation logic, database-free) | FR-1.1 to FR-1.3 (credentials, token claims, profile), FR-2.1, FR-2.3, FR-2.4, FR-3.1 to FR-3.3, FR-4.2 to FR-4.4, FR-5.3 (server bounds) |
| Executed Automated-integration against real PostgreSQL | FR-1.1, FR-1.2, FR-1.4, FR-1.6, FR-2.5, FR-3.4 to FR-3.6, FR-4.1, FR-4.3 to FR-4.5, FR-5.1, FR-5.4 |
| Executed only through the single local `demo-acceptance.mjs` run (not in `mvn verify`, not yet in CI) | FR-1.5, FR-2.2 (live items from catalog), FR-2.6 (end to end), FR-2.7 (live Bedrock), FR-5.2 |
| Not covered | `ACTIVE` to `MATURED` SQL update, result ordering, application startup refusal on a short `JWT_KEY`, snapshot rollback, AWS deployment |

Every FR sub-requirement now has at least one executed automated test, so the literal reading of PRD success metric SM-6 is met for the local runs of 2026-11-24. Several rows are partial (listed above), the HTTP acceptance script has been executed once locally, and **CI has not run**; do not read SM-6 as evidence of CI-enforced coverage.
