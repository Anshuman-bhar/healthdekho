# Domain Model

> **Provenance:** retroactive. The implementation preceded this document; it was written on 2026-11-24 by reading the code (`backend/src/main/java/com/healthdekho/**`, `db/migration/V1`, `V2`) and refreshed the same day after the Bedrock change. It describes what exists, not aspirations. Where the code differs from the README or the plan, see [Discrepancies](#discrepancies).

## Scope

A customer portal for insurance policy registration and premium tracking. Payments are ledger entries only; no money moves. Claims (FE-1) are out of scope and have no code, tables or APIs.

## Concepts

| Concept | Code | Table | Meaning |
| --- | --- | --- | --- |
| Customer | `core.Customer` | `customer` | An authenticated account holder (email, BCrypt hash, name, DOB, contact, `active`). No public sign-up; accounts are provisioned (demo fixtures in `V10`). |
| Product | `core.Product` | `insurance_product` | Catalog entry that defines terms available **now**: code, type (`TERM`, `HEALTH`, `SAVINGS` in practice; no CHECK), term months, frequency, premium per installment, sum insured, entry age range, `active`. |
| Policy | `core.CustomerPolicy` | `customer_policy` | A contract issued to a customer. Holds a **snapshot** of the product terms at issue time, a public `number`, start and maturity dates and `coverage_status` (`ACTIVE`, `MATURED`). |
| Installment | `core.Installment` | `premium_installment` | One scheduled premium: sequence, due date, grace end, base premium, principal paid, once-only assessed penalty, penalty paid. |
| Payment | `core.Payment` | `premium_payment` | An immutable ledger row applying part of a request to one installment, split into principal and penalty, with a public `reference`. |
| Recommendation request | `ai.RecommendationEntities.RecommendationRequest` (Spring Data JPA; `prompt_context` is `jsonb`) | `ai_recommendation_request` | One audited attempt to rank products, with outcome, calculated age, model name, prompt version and sanitized prompt context. |
| Recommendation item | `ai.RecommendationEntities.RecommendationItem` (API view: `ai.RecommendationController.Item`) | `ai_recommendation_item` | A validated ranked product (rank 1 to 3) with a model-written, rule-checked rationale sentence, suitability and `selected_for_registration`. |
| Business clock | `HealthDekhoApplication.businessClock` | n/a | `Clock` in zone `app.business-zone` (default `Asia/Kolkata`); all "today" decisions use it. |

Relationships: one customer has many policies, payments and recommendation requests; one product has many policies and recommendation items; one policy has many installments; one installment has many payments; one request has many (at most 3) items.

## Derived values (not stored)

| Value | Derivation | Code |
| --- | --- | --- |
| Interval months | MONTHLY 1, QUARTERLY 3, HALF_YEARLY 6, YEARLY 12 | `Rules.interval` |
| Installment count | `term_months / interval` | `Rules.preview` |
| Due date of installment *i* (0-based) | `start + i x interval` months, always from the original start | `Rules.due` |
| Grace end | `due_date + 1 month` (inclusive: penalty only when today is **after** grace end) | `Installment` constructor |
| Maturity date | `start + term_months months - 1 day` | `Rules.preview` |
| Total base premium | `count x premium` | `Rules.preview`, `LedgerService.summary` |
| Principal remaining | `premium - principal_paid` | `Installment` |
| Penalty remaining | `penalty_assessed - penalty_paid` | `Installment` |
| Outstanding | principal remaining + penalty remaining | `Installment.outstanding` |
| Installment status | `PAID` if outstanding is 0; else `OVERDUE` if today is after grace end; else `PARTIALLY_PAID` if anything paid; else `PENDING` | `Rules.status` |
| Policy payment status | same function applied to totals; overdue if any installment is overdue | `LedgerService.summary` |

## Invariants

**Identity and ownership**
1. The customer is identified only by the JWT subject; clients never supply a customer id.
2. Every policy, installment, payment and recommendation read is constrained by `customer_id`. Not owned or missing returns 404.
3. Email is stored lower-case and trimmed (CHECK `email = lower(btrim(email))`); login normalizes the same way.

**Policies**
4. At most one `ACTIVE` policy per (customer, product), enforced by partial unique index `one_active_contract`. Different customers, and past `MATURED` policies, do not conflict.
5. A policy copies product terms at issue; later catalog changes do not alter it.
6. Entry age = whole years between DOB and the start date and must be within the product's `min_age..max_age`, inclusive. Start must not precede DOB.
7. Term must divide evenly by the frequency interval (CHECK on `insurance_product`; also checked in `Rules.preview`).
8. A policy is created together with all its installments and (if used) its recommendation selection in one transaction.
9. Coverage status is separate from payment status: a fully paid policy remains `ACTIVE` until maturity. `ACTIVE` becomes `MATURED` when `maturity_date < today`, applied by `CustomerPolicyRepository.matureElapsed` (called from `PolicyService.synchronize`) before owner-scoped reads and registration.
10. `maturity_date >= start_date`; `(policy_id, sequence)` is unique; policy `number` is unique.

**Penalty and ledger**
11. A penalty is assessed at most once per installment: 10% of principal remaining on the first assessment after grace end, rounded HALF_UP to 2 decimals; `assessed_on` records when. DB constraints: `penalty_assessed` between 0 and `round(premium x 0.10, 2)`; `assessed_on` null implies zero penalty, otherwise `assessed_on > grace_end`.
12. Paid amounts are bounded: `principal_paid` in `0..premium`; `penalty_paid` in `0..penalty_assessed`.
13. Payment allocation is fee first, then principal. Amount must be positive (400) and not exceed outstanding (409).
14. Payment rows are immutable (JPA `@Immutable` and a trigger that rejects UPDATE and DELETE). Each row has `principal >= 0`, `penalty >= 0`, `principal + penalty > 0`.
15. A batch is all-or-nothing; one installment id may appear at most once per batch; at most 1000 items; method is one of `CASH`, `UPI`, `CARD`, `BANK_TRANSFER`, `NET_BANKING`.
16. Idempotency: `(customer_id, request_key, installment_id)` is unique; the same key with an identical fingerprint returns the original receipts, with a different fingerprint returns 409.
17. Policy `number` is `HDP-<year>-<UUID>`; payment `reference` is `TXN-HD-<UUID>` (seed rows use sequential references).

**Recommendations**
18. Only server-computed eligible candidates (active product, age within range, no active unmatured policy for the customer) can ever be recommended.
19. Each attempt is recorded with exactly one outcome: `SUCCESS`, `EMPTY`, `PROVIDER_FAILURE`, `INVALID_OUTPUT` or `STALE`.
20. Items exist only for `SUCCESS`. `(request_id, product_id)` and `(request_id, rank)` are unique; rank 1..3; suitability `HIGH` or `MEDIUM`.
21. An item can be consumed by registration once, only by its owner, only for its own product, only when the request outcome is `SUCCESS`.
22. The model never writes policies or payments and never computes money.

## State summary

```mermaid
stateDiagram-v2
  [*] --> ACTIVE: register (maturity not before today)
  [*] --> MATURED: register (maturity before today)
  ACTIVE --> MATURED: maturity_date before today (lazy, on owner read)
  MATURED --> [*]
```

```mermaid
stateDiagram-v2
  [*] --> PENDING
  PENDING --> PARTIALLY_PAID: part payment
  PENDING --> PAID: full payment
  PARTIALLY_PAID --> PAID: remaining paid
  PENDING --> OVERDUE: today after grace end
  PARTIALLY_PAID --> OVERDUE: today after grace end
  OVERDUE --> PAID: principal and fee paid
```

`OVERDUE` takes display precedence over `PARTIALLY_PAID`; paid amounts are preserved. Status is derived on read, not stored.

## Discrepancies

Differences between the code and the README or the session plan, found while writing these documents. Status notes were refreshed on 2026-11-24 after the Bedrock implementation; numbering is unchanged. Further known gaps not numbered above: no `@ControllerAdvice`, no login rate limiting, JWT without revocation, and the demo migrations V10/V11 share the Flyway version space with production migrations. **Resolved 2026-11-24 (not numbered):** the assessment asks for Spring Data JPA for database operations, and the code first used one Spring Data repository, an `EntityManager` store (`CoreStore`) and `JdbcTemplate` in `ai`; `CoreStore` was deleted and all persistence now goes through 8 Spring Data repositories (`ProductRepository`, `CustomerPolicyRepository`, `InstallmentRepository`, `PaymentRepository`, `CustomerRepository`, `RecommendationRequestRepository`, `RecommendationItemRepository`, `CatalogProductRepository`), with no `JdbcTemplate`, `JdbcClient` or `EntityManager` left in `backend/src/main`.

| # | Topic | Plan or README says | Code does |
| --- | --- | --- | --- |
| 1 | Module layout | Plan: features identity, catalog, policies, billing, recommendations, search | Three packages: `identity`, `core` (catalog, policies, billing, search together), `ai` |
| 2 | Recommendation rationale | Plan: model returns structured code, rank, rationale, suitability | **Resolved 2026-11-24 (contract v2).** The model now returns code, rank, suitability, a `reason` enum and a `rationale` sentence. The reason is checked against product facts; the rationale is model-written but must pass format, wording and number rules, else the item is dropped. Earlier it was fixed server text mapped from the enum |
| 3 | Recommendation DOB | Plan and README: age comes from the authenticated profile unless omitted | **Still open.** Client may supply `dob` in the request and it is used for age (registration still uses the profile DOB). Only the age band, never the DOB, reaches the model |
| 4 | Idempotency storage | Plan: persisted request identity | `request_key` and `fingerprint` are columns on `premium_payment`; there is no separate table |
| 5 | Error body | Plan: consistent ProblemDetail body | Spring default `ProblemDetail` from `ResponseStatusException`; no custom fields |
| 6 | Prompt version in demo data | n/a | **Still true (historic sample).** Demo history rows use `rec-v1` and model `configured-chat-model/deployment-v1`; runtime now writes `bedrock-rank-v2` and `bedrock:<modelId>` (earlier `catalog-rank-v1` and the OpenAI model name) |
| 7 | Database version | README: "tested with 18"; compose and CI use `postgres:18` | **Still true.** `SETUP_COMPLETE.md` records a local run on PostgreSQL 17.10; the 2026-11-24 integration and acceptance runs used PostgreSQL 18 |
| 8 | Provider | README: OpenAI-compatible service via `AI_BASE_URL` | **Resolved 2026-11-24.** Amazon Bedrock (Spring AI Converse) is implemented and the OpenAI dependency and `AI_API_KEY`/`AI_BASE_URL`/`AI_MODEL` are gone; README now documents Bedrock. Live-verified; no AWS deployment (ADR-008) |
| 9 | Token lifetime | Plan: short-lived JWT | 30 minutes, no refresh, no revocation |
| 10 | Payment replay | n/a | Replay of an identical request returns 201 with the original receipts (not 200) |
| 11 | Search combinations | README: "name, number or number plus DOB" | Exactly one of number or name is required; name plus DOB and DOB alone are 400; name matching is case-insensitive substring within the caller's own policies |
| 12 | Start date | Plan: validate date ordering | Only `start >= DOB` and year at most 9999; backdated starts create `MATURED` policies with immediately overdue installments, future starts create `ACTIVE` policies |
| 13 | Integration tests | Plan: Testcontainers against real PostgreSQL | **Resolved 2026-11-24 (without Testcontainers).** `PostgresIntegrationTest` (7 tests) and `RecommendationStoreIntegrationTest` (2 tests) run against a disposable PostgreSQL supplied through `TEST_DB_URL`/`TEST_DB_USER`/`TEST_DB_PASSWORD`; they are skipped when `TEST_DB_URL` is unset. Testcontainers is not used. The CI `acceptance` job also runs `tests/demo-acceptance.mjs` over HTTP |
| 14 | Secret hygiene | README: no secrets in the repo | **Partly resolved.** The literal `DB_PASSWORD` and `JWT_KEY` values were removed from `SETUP_COMPLETE.md`, but they were exposed in it earlier and should still be rotated. `.env` is git-ignored; `SETUP_COMPLETE.md` still is not. No AWS keys exist anywhere in the repo |
| 15 | Inactive customer | n/a | `GET /me` returns 401; `lockActive` endpoints return 404; `GET .../payments` and `/recommendations*` do not check `active` |
