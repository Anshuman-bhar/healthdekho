# API Contract (`/api/v1`)

> **Provenance:** retroactive. Read from `core.PolicyController`, `core.Contracts`, `identity.IdentityController`, `ai.RecommendationController` and the services on 2026-11-24, and updated the same day for the Bedrock implementation (429 limit, 503 rules, model-written rationale). Not generated from an OpenAPI document (none exists); `tests/demo-acceptance.mjs` is the executable check and was run on 2026-11-24 against the built jar on a fresh PostgreSQL 18 with live Bedrock (pass).

## Conventions

| Topic | Rule |
| --- | --- |
| Base path | `/api/v1`; the SPA uses the relative base, the dev server proxies `/api` to `localhost:8080` |
| Auth | `Authorization: Bearer <JWT>` on everything except `POST /auth/login`. HS256, issuer `healthdekho`, audience `healthdekho-customer`, 30 minutes. The owner is the token subject. A missing or invalid token gets 401 from Spring Security (empty body, `WWW-Authenticate` header, not a ProblemDetail) |
| Content type | JSON in and out |
| Money | Strings with exactly 2 decimals, for example `"1250.00"`. Request amounts (`PaymentItem.amount`) are JSON numbers or numeric strings parsed as `BigDecimal` |
| Dates | ISO `yyyy-MM-dd`; instants ISO-8601 UTC |
| Errors | Spring `ProblemDetail` (`application/problem+json`: `type`, `title`, `status`, `detail`, `instance`). `detail` is the reason text for service errors (SPA shows it) |
| Status codes | 200 read; 201 created; 400 malformed or invalid input; 401 bad credentials or token; 404 missing **or not owned**; 409 state conflict; 429 daily recommendation limit; 503 AI unavailable |
| Ownership | Every resource is scoped to the token subject; another customer's number or id is a 404. An inactive customer gets 404 on most core endpoints and 401 on `/me` |
| CORS | One origin (`FRONTEND_ORIGIN`), methods GET, POST, OPTIONS; headers `Authorization`, `Content-Type`, `Idempotency-Key` |
| Validation failures | Bean validation and malformed JSON, bad enum values, bad date format, non-numeric path variables and a missing `Idempotency-Key` header are all 400 |

## Endpoint summary

| Method | Path | Success | Purpose |
| --- | --- | --- | --- |
| POST | `/auth/login` | 200 | Exchange email and password for a JWT |
| GET | `/me` | 200 | Current profile |
| GET | `/products` | 200 | Products the customer may still register |
| GET | `/policies` | 200 | Own policies with balances |
| GET | `/policies/search` | 200 | Paged search within own policies |
| GET | `/policies/{number}` | 200 | One own policy |
| POST | `/policies/preview` | 200 | Server-calculated terms for a registration |
| POST | `/policies` | 201 | Register a policy and generate its schedule |
| GET | `/policies/{number}/installments` | 200 | Schedule with balances |
| GET | `/policies/{number}/payments` | 200 | Payment history |
| POST | `/policies/{number}/payments` | 201 | Post a payment batch (idempotent) |
| POST | `/recommendations` | 201 | Generate and store recommendations |
| GET | `/recommendations/{id}` | 200 | Read an own stored result |

## Records

### Identity (`identity.IdentityController`)

```text
Login   { email: string  @NotBlank @Email @Size(max=254),
          password: string @NotBlank @Size(max=128) }
Token   { token: string }
Profile { id: long, name: string, email: string, dob: date, phone: string }   // phone = customer.contact
```

### Core (`core.Contracts`)

```text
ProductView     { id: long, code, name, type: string, termMonths: int, frequency: string,
                  premium: money, sumInsured: money }
Registration    { productId: Long @NotNull @Positive, startDate: date @NotNull,
                  recommendationItemId: Long? @Positive }
Preview         { startDate: date, maturityDate: date, installmentCount: int, totalBasePremium: money }
Summary         { number, customerName: string, dob: date, productId: long, productCode, name, type: string,
                  termMonths: int, frequency, premium: money, sumInsured: money, startDate: date,
                  maturityDate: date, coverageStatus: "ACTIVE"|"MATURED",
                  paymentStatus: "PAID"|"OVERDUE"|"PARTIALLY_PAID"|"PENDING",
                  totalBasePremium: money, principalPaid: money, principalRemaining: money,
                  penaltyRemaining: money, totalOutstanding: money }
PageResult      { content: Summary[], number: int, size: int, totalElements: long, totalPages: long }
InstallmentView { id: long, sequence: int, dueDate: date, graceEnd: date, premium: money,
                  principalPaid: money, principalRemaining: money, penaltyAssessed: money,
                  penaltyRemaining: money, outstanding: money,
                  status: "PAID"|"OVERDUE"|"PARTIALLY_PAID"|"PENDING" }
Method          enum CASH | CARD | UPI | BANK_TRANSFER | NET_BANKING
PaymentItem     { installmentId: Long @NotNull @Positive, amount: BigDecimal @NotNull @DecimalMin("0.01")
                  @Digits(integer=17, fraction=2) }
PaymentBatch    { method: Method @NotNull, items: PaymentItem[] @NotEmpty @Size(max=1000) }
PaymentView     { reference: string, installmentId: long, sequence: int, date: date, method: Method,
                  amount: money, principal: money, penalty: money }   // amount = principal + penalty
```

`Summary.penaltyRemaining` is the sum of unpaid assessed penalties; fees are assessed lazily when a read or payment occurs after grace end.

### Recommendations (`ai.RecommendationController`)

```text
Input  { dob: date?, goals: string? @Size(max=240), preferredTermMonths: Integer? @Min(1) @Max(1200),
         type: string? @Pattern("TERM|HEALTH|SAVINGS") }
Result { id: long, outcome: string, createdAt: instant, items: Item[] }
Item   { id: long, productId: long, code, name, type: string, termMonths: int, frequency: string,
         premium: money, sumInsured: money, rank: int, rationale: string, suitability: "HIGH"|"MEDIUM",
         selected: boolean }
```

Item money values use `BigDecimal.toPlainString()` of the database `NUMERIC(19,2)` value, so they also show two decimals.

## Endpoints

### POST `/auth/login`
- Public. Request `Login`. Response 200 `Token` with `Cache-Control: no-store`.
- 400 validation. 401 `Invalid email or password.` for unknown email, wrong password or inactive account (an unknown email still performs a BCrypt comparison).
- Email is trimmed and lower-cased before lookup.

### GET `/me`
- Response 200 `Profile`. 401 when the token is invalid or the account is missing or inactive (`Account unavailable.`).

### GET `/products`
- Response 200 `ProductView[]` ordered by `code`: active products for which the caller has no `ACTIVE` policy. Applies the maturity transition first.
- Ownership: result depends on the caller only. 404 if the customer is inactive.

### GET `/policies`
- Response 200 `Summary[]` ordered by policy `number`, own policies only (including `MATURED`).

### GET `/policies/search`
- Query: `number?`, `name?`, `dob?` (date), `page` default 0, `size` default 20.
- Allowed combinations: `number` alone; `name` alone; `number` + `dob`. Rejected with 400: none, `dob` alone, `name` + `dob`, `number` + `name`, blank or over 200 characters, `page < 0`, `size < 1` or `> 100`.
- `number` and `dob` are exact; `name` is a case-insensitive substring of the caller's own name. Always filtered by `customer_id = caller`, ordered by `number`. A non-matching `dob` or another customer's number returns an empty page, not an error.
- Response 200 `PageResult`.

### GET `/policies/{number}`
- Response 200 `Summary`. 404 when the number does not exist or is not owned.

### POST `/policies/preview`
- Request `Registration`. Response 200 `Preview`; nothing is persisted.
- 400: start before DOB, year above 9999, entry age outside product limits, invalid terms (term not divisible by interval, non-positive amounts), unknown frequency, bean validation.
- 404: product missing or inactive, or `recommendationItemId` not found for this customer and product, or its request outcome is not `SUCCESS`.
- 409: active policy already exists for the product; recommendation item already selected.

### POST `/policies`
- Request `Registration`; same checks as preview. Response 201 `Summary` (no `Location` header). Writes the policy, all installments and, when `recommendationItemId` is present, marks the item selected, in one transaction.
- Concurrent duplicate registrations by one customer are serialized by the customer row lock, so the second sees the first policy and gets the 409 from the application pre-check; `one_active_contract` is the database backstop (a violation reaching it would surface as a generic server error, since code maps no constraint exception).
- Note: the start date has no allowed window (see domain model, discrepancy 12).

### GET `/policies/{number}/installments`
- Response 200 `InstallmentView[]` ordered by `sequence`. May assess and persist a due penalty. 404 when not owned.

### GET `/policies/{number}/payments`
- Response 200 `PaymentView[]` ordered by date descending, then id descending, for installments of the owned policy. 404 when not owned.

### POST `/policies/{number}/payments`
- Headers: `Idempotency-Key` (required; `[A-Za-z0-9._:-]{1,128}`). Body `PaymentBatch`. Response 201 `PaymentView[]`, one per installment, ordered by installment id.
- 400: missing or malformed key, empty or over-1000 items, repeated `installmentId`, amount below 0.01 or more than 2 decimals, unknown method.
- 404: policy not owned, or any installment id not belonging to that policy.
- 409: same key with a different payload (fingerprint = SHA-256 of `policyId|method|id:amount` pairs sorted by id); amount exceeds the installment's outstanding balance.
- An exact replay (same key, same payload) returns the original receipts with 201 and writes nothing. Allocation: penalty first, then principal. All items commit or none do. No funds move.

### POST `/recommendations`
- Request `Input` (all optional; `dob` defaults to the profile DOB). Response 201 `Result` with `Location: /api/v1/recommendations/{id}`.
- `EMPTY` outcome (no eligible candidates) is 201 with `items: []`; the model is not called.
- 400: invalid input or `dob` in the future or age over 125 (nothing is audited).
- 429 `Daily recommendation limit reached. You can still register from the catalog.`: the customer already has `healthdekho.ai.daily-limit` (default 20, `AI_DAILY_LIMIT_PER_CUSTOMER`) recommendation requests in the last rolling 24 hours. Returned before any provider call; no audit row is written.
- 409: `STALE`, product availability changed between candidate selection and storing. Audited, no items.
- 503 with `Recommendations are temporarily unavailable. You can still register from the catalog.`: Bedrock region (`AWS_REGION`) or model (`BEDROCK_MODEL_ID`) not configured, a Bedrock error or timeout (`PROVIDER_FAILURE`), or invalid model output: a structural violation, or no item surviving verification (`INVALID_OUTPUT`). Both are audited. Items whose claim or rationale fails verification are dropped silently when at least one item survives; the result is still 201 `SUCCESS` with fewer items (ranks renumbered).
- `rationale` in an `Item` is model-written prose constrained by server rules (see [ai-schema.md](ai-schema.md)); all other item fields come from PostgreSQL.

### GET `/recommendations/{id}`
- Response 200 `Result` with items ordered by `rank`. 404 `Recommendation resource not found.` when missing or not owned.

### Outside `/api/v1`
- `GET /actuator/health` and `/actuator/health/**` are unauthenticated (used by the container health check). Management exposure is limited to `health`.

## Not provided

No endpoints exist for claims, sign-up, logout (client-side only), token refresh, product management, policy cancellation or editing, payment reversal, or listing recommendation history.
