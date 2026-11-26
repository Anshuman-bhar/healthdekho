# HealthDekho

HealthDekho is a customer insurance portal. It covers login, discovery, AI recommendations, registration, premium accounting and customer-scoped policy search (FR-1 through FR-5). A payment is an internal ledger entry, not a transfer of funds. Claim processing is deliberately out of scope.

## Run locally

Requirements: Java **21**, Node.js 22.12+ with npm, and PostgreSQL (tested with 18). For a fresh local database, use Docker Compose; alternatively create an empty PostgreSQL database and a role that owns its schema. Flyway creates the tables. Never point the demo profile at a production database.

In PowerShell, from the project directory:

```powershell
$env:DB_PASSWORD = [Guid]::NewGuid().ToString('N')
$env:JWT_KEY = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:SPRING_PROFILES_ACTIVE = 'demo'
docker compose up -d --wait postgres          # database only, published on 127.0.0.1:5433
$env:DB_URL = 'jdbc:postgresql://localhost:5433/healthdekho'; $env:DB_USER = 'healthdekho'
$env:JAVA_TOOL_OPTIONS = '-Duser.timezone=Asia/Kolkata'   # the container's PostgreSQL rejects the legacy "Asia/Calcutta" zone name
cd backend
.\mvnw.cmd spring-boot:run
```

On Windows PowerShell 5.1, replace the JWT key generation line with:

```powershell
$bytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes); $rng.Dispose()
$env:JWT_KEY = [Convert]::ToBase64String($bytes)
```

Keep the same database password across restarts of an existing volume. Set `DB_URL` and `DB_USER` if not using the Compose defaults (`jdbc:postgresql://localhost:5432/healthdekho`, `healthdekho`). Store production credentials in a secret manager. Do not enable `demo` on production. Use HTTPS and set `FRONTEND_ORIGIN` to the deployed browser origin.

In a second terminal:

```powershell
cd frontend
npm ci
npm run dev
```

Open the local Vite URL. With the `demo` profile, sign in as `aarav.sharma@example.com`, `meera.iyer@example.com` or `rohan.verma@example.com` using the local fixture password `DemoHealth123!`. These are public demo identities, not production credentials.

Development requests under `/api` are proxied to Spring Boot on port 8080. For deployment, serve the built client behind an HTTPS reverse proxy that forwards `/api` to the backend. JWTs are bearer credentials; sign out on shared devices. The business zone defaults to `Asia/Kolkata` and can be changed with `BUSINESS_ZONE`.

### Recommendation provider (Amazon Bedrock)

Recommendations use Spring AI's Amazon Bedrock **Converse** model. Set these in the **backend** environment before startup:

| Variable | Purpose | Example |
|---|---|---|
| `AWS_REGION` | Bedrock region | `ap-south-1` |
| `BEDROCK_MODEL_ID` | Model or inference-profile ID enabled in your account | `apac.amazon.nova-lite-v1:0` |
| `BEDROCK_MAX_TOKENS` | Output cap per call (optional, default 600) | `600` |
| `AI_DAILY_LIMIT_PER_CUSTOMER` | Billable calls per customer per 24 h (optional, default 20) | `20` |

**Credentials are never configured in this project.** The AWS SDK default chain supplies them: `AWS_ACCESS_KEY_ID`/`AWS_SECRET_ACCESS_KEY` (and `AWS_SESSION_TOKEN` for temporary keys), an `AWS_PROFILE`/SSO profile, or an attached IAM role. The identity needs only `bedrock:InvokeModel` on the chosen model or profile. If region or model is blank, recommendation requests fail closed with a service-unavailable error and the catalog, registration, payment and search flows keep working. Run `.\mvnw.cmd verify` with `RUN_AI_SMOKE=true`, `AWS_REGION` and `BEDROCK_MODEL_ID` set to exercise one live synthetic Bedrock call (it bills a few tokens).

### Verify

Run `.\mvnw.cmd verify` in `backend` (unit tests plus a JaCoCo report at `backend/target/site/jacoco/index.html`) and `npm test` followed by `npm run build` in `frontend`. To run the real-PostgreSQL integration test, point it at a **disposable empty database**: set `TEST_DB_URL` (for example `jdbc:postgresql://localhost:5432/healthdekho_test`), `TEST_DB_USER` and `TEST_DB_PASSWORD`; without them it is skipped. For a full HTTP/database acceptance check, start the backend with the `demo` profile on a **fresh disposable database**, set `TEST_API_URL` (for example `http://localhost:8080/api/v1`) and `DEMO_PASSWORD`, then run `node tests\demo-acceptance.mjs` from the root. These checks write data; do not run them against customer data.

### Containers

The whole stack (PostgreSQL 18, Spring Boot backend, nginx-served React frontend) runs from `compose.yaml`:

```powershell
.\scripts\stack.ps1 up        # build, start, wait until healthy; loads AWS credentials from your CLI profile into this shell only
.\scripts\stack.ps1 status    # container health and frontend probe
.\scripts\stack.ps1 logs -Service backend
.\scripts\stack.ps1 down      # stops and removes containers; the database volume is kept
```

Open http://localhost:8081. `DB_PASSWORD`, `JWT_KEY` and (optionally) `SPRING_PROFILES_ACTIVE` come from `.env`; `AWS_REGION`/`BEDROCK_MODEL_ID` default in the script (`-Region`, `-ModelId`, `-AwsProfile`, `-NoAws` change them). Nothing secret is stored in an image or in `compose.yaml`; AWS credentials are injected at run time and are visible to anyone who can run `docker inspect` on your machine. On AWS use a task role instead of keys.

- **Ports** (loopback only): frontend 8081, PostgreSQL 5433. The backend is not published; it is reached through nginx at `/api/`. `/actuator/*` is not routed publicly. Override with `FRONTEND_PORT` and `POSTGRES_HOST_PORT`.
- **Storage:** named volume `healthdekho_pgdata`. `docker compose down` keeps it; only `down -v` deletes it. `POSTGRES_PASSWORD` is applied once, when the volume is first created.
- **Migrations:** Flyway runs on backend start (`demo` profile also loads sample data; leave `SPRING_PROFILES_ACTIVE` empty for a clean schema).
- **Health checks:** PostgreSQL `pg_isready`, backend `/actuator/health`, frontend `/healthz`; start-up is ordered by health.
- **Local PostgreSQL on port 5432** (a Windows installation) is unaffected; the containers use their own database and volume.
- **JVM time zone:** if you run the backend or tests on Windows against the container database, set `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Kolkata` (see above). Inside containers the JVM uses UTC and needs nothing.
- **Smoke tests:** `node tests\container-readonly-check.mjs` (read-only) and `node tests\container-smoke.mjs` (writes one policy and one payment) with `TEST_API_URL=http://localhost:8081/api/v1` and `DEMO_PASSWORD`. Run the writing tests on a throwaway stack: `$env:FRONTEND_PORT=8082; $env:POSTGRES_HOST_PORT=5434; docker compose -p hdtest up -d --wait` then `docker compose -p hdtest down -v`.

## Design

The backend is a modular Spring Boot 3.5.7 application with REST controllers, record DTOs, transactional services, Spring Data JPA and PostgreSQL. The React client is not an authority on age eligibility, ownership, contract terms, payment amounts or model suggestions. The backend derives identity from the verified JWT. A policy number is a reference, not a permission to read or pay.

```
customer ----< customer_policy >---- insurance_product
                   |
                   +----< premium_installment ----< premium_payment

customer ----< ai_recommendation_request ----< ai_recommendation_item >---- insurance_product
```

A product describes terms available **now**. An issued policy records the terms the customer accepted. Only one active policy per customer/product is allowed. Coverage status is separate from payment status: paying all installments does not end coverage.

Installments are anchored to the original start date; inclusive maturity is `start + term - 1 day`. Billing separates principal and fees. The inclusive grace period ends one calendar month after each due date. After that, a one-time 10% charge applies to unpaid installment principal, never to an earlier fee. Partial and multi-installment payments retain per-installment history. Automated tests should use a fixed business date when asserting overdue balances against sample data.

## Assessment walkthrough

| Requirement | Exercise | Expected result |
|---|---|---|
| FR-1 | Sign in as Aarav; inspect dashboard and catalog. Repeat as Rohan. | Aarav sees his Secure Term policy but cannot register another active one. Rohan initially has no policies. |
| FR-2 | Request a recommendation with a configured model; repeat with the provider unavailable. | Only available database products may be recommended. Failure is explicit and never prevents browsing the catalog. |
| FR-3 | Register an available product; inspect the confirmation, dashboard and schedule. | One policy number and the full schedule persist. Re-submitting cannot create another active policy. |
| FR-4 | Inspect `HDP-2026-0001`; select one or more unpaid installments and make a partial payment. | A server-dated receipt is recorded, history reconciles to the summary, and retrying the same request cannot charge twice. |
| FR-5 | Search by own name, number or number plus DOB; try another customer's number. | Results show the authenticated customer's policies only. Unsupported combinations are rejected. |

Numerical reference: Aarav's term policy starts on 2026-11-20, has 240 monthly installments of 1,250.00, totals 300,000.00 and matures on 2046-11-19. The second installment has a 500.00 sample payment. On 2027-01-20 its remaining principal is 750.00 with no fee; on 2027-01-21 the same balance attracts a single 75.00 fee. Meera's one-installment policy has zero balance but remains active until maturity.
