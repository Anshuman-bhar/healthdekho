# CI/CD

> **Status: CI defined, not executed on GitHub.** `.github/workflows/ci.yml` exists in the repository. It has not been run on GitHub Actions or on any local runner (the folder is not a git repository and has no remote), so every statement below describes what the file says, not what has been observed. There is no CD: nothing in the repository deploys the application or provisions infrastructure. The AWS topology in [../architecture/aws-topology.md](../architecture/aws-topology.md) is **proposed, not deployed**.
>
> The equivalent steps were run by hand on 2026-11-24 (see [test-report.md](test-report.md)): backend `mvn verify` (46 tests, 0 failures; with a real PostgreSQL 18 and the Bedrock opt-ins, 0 skipped; JaCoCo 90.4% instruction / 77.5% branch), frontend `npm test` and `npm run build`, `tests/demo-acceptance.mjs` against the built jar on a fresh PostgreSQL 18 with live Bedrock (pass), and the Docker images were built and the Compose stack run locally (container smoke, browser and acceptance checks passed on a throwaway stack). **None of this ran on GitHub, including the new `containers` job.**

## Triggers and permissions

- Runs on push to `main` and on every pull request.
- `permissions: contents: read` only. No job writes to the repository, packages or releases.

## Jobs

| Job | Runner | What it does | Depends on |
| --- | --- | --- | --- |
| `backend` | `ubuntu-latest` | Starts a `postgres:18` service (database `healthdekho_it`), checks out the code, sets up Temurin Java 21 with the Maven cache, runs `mvn -B -ntp verify` in `backend/` with `TEST_DB_URL`, `TEST_DB_USER` and `TEST_DB_PASSWORD` set so `PostgresIntegrationTest` runs (unit tests, integration tests, JaCoCo report, package). Then uploads `backend/target/site/jacoco` as artifact `jacoco-report` and `backend/target/healthdekho-1.0.0.jar` as `backend-jar` (both 7-day retention). | none |
| `frontend` | `ubuntu-latest` | Sets up Node 22 with the npm cache keyed on `frontend/package-lock.json`, then runs `npm ci`, `npm test` and `npm run build` in `frontend/`. | none |
| `containers` | `ubuntu-latest` | Runs `docker compose build` (backend and frontend images) with throwaway placeholders `DB_PASSWORD=ci-throwaway-db` and `JWT_KEY=ci-placeholder-not-used-for-build`. It builds only: it does not start the stack, push or scan images. | none |
| `acceptance` | `ubuntu-latest` | Starts a second `postgres:18` service, downloads the `backend-jar` artifact, starts the jar with `SPRING_PROFILES_ACTIVE=demo`, polls `GET /api/v1/me` until it returns 401 (up to about 120 seconds), then runs `node tests/demo-acceptance.mjs` against `http://localhost:8080/api/v1`. | `backend` |

The `backend` job's integration tests (`PostgresIntegrationTest` and `RecommendationStoreIntegrationTest`) and the `acceptance` job are the automated checks of database behaviour (migrations, one-active-policy index, immutable payments, concurrent registration, idempotent payments, ownership 404s, scoped search, persisted recommendations). Both write to disposable service databases that exist only for the job. The integration tests do not use Testcontainers; they need the service container's connection details. No frontend coverage is collected in CI, and the container smoke tests (`tests/container-smoke.mjs`, `tests/e2e/container-ui-check.mjs`) are not part of CI.

## Secrets

**The workflow needs no repository secrets.** It uses none of `secrets.*`.

| Value | Where it comes from | Why it is acceptable |
| --- | --- | --- |
| `JWT_KEY` | Generated at run time inside the `acceptance` step (`head -c 32 /dev/urandom \| base64`); a non-functional placeholder in the `containers` build job | Exists only for the job, never stored |
| `DB_PASSWORD` / `POSTGRES_PASSWORD` | Literal `ci-throwaway-db` in the workflow | Password for a throwaway service container destroyed with the job; not a real credential. Do not reuse this value anywhere |
| `DEMO_PASSWORD` | Literal `DemoHealth123!` | The public local fixture password documented in the README for the `demo` profile |
| `AWS_*`, `BEDROCK_MODEL_ID`, `RUN_AI_SMOKE` | **Not set** | Recommendation generation is unavailable in CI (fails closed with 503); the acceptance script's recommendation steps run only with `TEST_EXPECT_AI=true`, which CI does not set; `BedrockLiveSmokeTest` is skipped |

Keep it this way: do not add AWS access keys, any AI key or any production credential to the workflow, repository variables or logs.

## Amazon Bedrock and CI

Amazon Bedrock is the implemented AI provider (ADR-008; Spring AI Converse, live-verified from a developer machine and from the local backend container on 2026-11-24). CI keeps it out of the picture:

- The default `backend` job runs without network access to AWS and without credentials; `BedrockAdapterTest` uses a stubbed `BedrockRuntimeClient`, and `RecommendationServiceTest` uses a mocked model.
- `BedrockLiveSmokeTest` stays skipped unless `RUN_AI_SMOKE=true`, `AWS_REGION` and `BEDROCK_MODEL_ID` are all set (it bills a few tokens). The acceptance script's live-AI assertions run only with `TEST_EXPECT_AI=true`.
- If a live test is ever run in CI, put it in a **separate, manually triggered workflow** (`workflow_dispatch`) that uses GitHub OIDC to assume a short-lived IAM role (`permissions: id-token: write`, `aws-actions/configure-aws-credentials`). The role should allow only `bedrock:InvokeModel` on the chosen model or inference profile ARN. Never store long-lived AWS access keys as repository secrets, and use synthetic data only. No such workflow or role exists.

## Known gaps and risks

1. **Never executed on GitHub.** The `backend` job's PostgreSQL service and `TEST_DB_*` wiring, the `containers` and `acceptance` jobs, the artifact names and the `postgres:18` services are unproven in CI (the same commands passed locally).
2. **No deployment, release or environment promotion** exists. Releases are described in [release-notes.md](release-notes.md) but are not automated. The `containers` job only builds the images; nothing pushes or scans them.
3. **Node version.** CI pins Node 22; the local verification used Node 24.19.0. The README requires Node 22.12+.
4. **PostgreSQL version.** CI and Compose use `postgres:18`; the 2026-11-24 integration and acceptance runs used PostgreSQL 18; the older `SETUP_COMPLETE.md` run used 17.10.
5. **No dependency, SAST or secret scanning** step is defined.
6. **Fixture dates.** The acceptance script depends on seeded fixtures and the business date; it must run on a fresh database every time.
