# AI Recommendation Schema

> **Provenance:** retroactive, then updated for the 2026-11-24 Amazon Bedrock implementation. Derived from `ai.RecommendationController`, `RecommendationService`, `Ranking`, `RecommendationProvider`, `RecommendationStore`, `db/migration/V2__recommendation_audit.sql` and the demo seed `V11`. Describes the **current** contract (**v2**, prompt version `bedrock-rank-v2`) through Spring AI's Amazon Bedrock **Converse** model (see ADR-008). The earlier OpenAI-compatible path and its server-side rationale templates no longer exist. Verified 2026-11-24 with a live Bedrock call (`apac.amazon.nova-lite-v1:0`, `ap-south-1`) by `tests/demo-acceptance.mjs` and by `BedrockAdapterTest` (stubbed client, no network); no AWS deployment exists.

## Flow

```mermaid
sequenceDiagram
  participant C as Client (SPA)
  participant S as RecommendationService
  participant D as PostgreSQL
  participant M as RecommendationModel
  C->>S: POST /api/v1/recommendations (Input)
  S->>D: read profile dob if omitted
  S->>D: count this customer's requests in the last 24 h
  alt at or over the daily limit (default 20)
    S-->>C: 429 (no provider call, no audit row)
  end
  S->>D: candidates by age and ownership
  alt no candidates
    S->>D: insert request outcome EMPTY
    S-->>C: 201 Result with no items
  else candidates
    S->>M: rank(safeContext JSON) outside any DB transaction
    alt region or model not configured, Bedrock error or timeout
      S->>D: insert request outcome PROVIDER_FAILURE
      S-->>C: 503
    else structural violation, or no item survives verification
      S->>D: insert request outcome INVALID_OUTPUT
      S-->>C: 503
    else at least one verified item (others dropped, ranks renumbered)
      S->>D: one transaction: recheck candidates, insert request and items
      alt candidates changed
        S-->>C: 409 (request stored as STALE, no items)
      else
        S-->>C: 201 Result outcome SUCCESS
      end
    end
  end
```

## Request

`POST /api/v1/recommendations` (authenticated; owner from JWT). All fields optional.

```json
{
  "dob": "2000-01-10",
  "goals": "I want health cover for my family",
  "preferredTermMonths": 12,
  "type": "HEALTH"
}
```

| Field | Validation | Use |
| --- | --- | --- |
| `dob` | ISO date; must not be in the future; resulting age at most 125 (else 400). Defaults to the profile DOB. A client-supplied value is still accepted (known gap) | Age for candidate filtering and the age band only. **Neither DOB nor exact age is sent to the model** |
| `goals` | max 240 chars | Matched locally against fixed word lists; **text itself is not sent or stored** |
| `preferredTermMonths` | integer 1..1200 | Sent as `termMonths`; used for `TERM_MATCH` |
| `type` | `TERM`, `HEALTH` or `SAVINGS` | Sent as `type`; used for `TYPE_MATCH` |

Goal matching (`Ranking.GOALS`, case-insensitive, word boundaries): `TERM` for `term`, `family protection`, `income protection`; `HEALTH` for `health`, `medical coverage`, `hospital cover`; `SAVINGS` for `savings`, `saving`, `retirement`.

## Candidate set (server side, before any model call)

`RecommendationStore.candidates(owner, age, today)`: products with `active` and `age BETWEEN min_age AND max_age`, excluding any product for which the customer has a policy with `coverage_status='ACTIVE' AND maturity_date >= today`. Ordered by `code`. Age is `Period.between(dob, today).getYears()` in the business zone.

## Prompt context (what the model receives and what is stored)

The user message is exactly this JSON (`Ranking.Context`), and the same string is stored in `ai_recommendation_request.prompt_context`:

```json
{
  "type": "HEALTH",
  "termMonths": 12,
  "goalTypes": ["HEALTH"],
  "ageBand": "20-29",
  "candidates": [
    { "code": "HD-HEALTH-001", "type": "HEALTH", "termMonths": 12 },
    { "code": "HD-SAV-001", "type": "SAVINGS", "termMonths": 120 }
  ]
}
```

| Field | Source |
| --- | --- |
| `type` | `Input.type` (null if omitted) |
| `termMonths` | `Input.preferredTermMonths` (null if omitted) |
| `goalTypes` | Product types whose word list matched `goals` (empty if none) |
| `ageBand` | Decade of the calculated age, e.g. `40-49` (`Ranking.ageBand`) |
| `candidates[]` | `code`, `type`, `termMonths` of each eligible product |

Never included: customer id, name, email, contact, DOB, exact age, raw goals text, premiums, sums insured. The exact calculated age is stored separately in `calculated_age`.

System instructions (`RecommendationProvider.INSTRUCTIONS`, prompt version `bedrock-rank-v2`) in substance: rank one to three distinct candidates using only the supplied codes; output only JSON `{"items":[{"code","rank","suitability","reason","rationale"}]}` with ranks 1, 2, 3 in order; `suitability` is `HIGH` or `MEDIUM`; `reason` must be true (`TYPE_MATCH`, `TERM_MATCH`, `GOAL_MATCH`, else `ELIGIBLE`); `rationale` is one plain sentence of 20 to 200 characters about the stated preferences and age band, with digits only for term lengths or the age band; never mention prices, returns, guarantees or any fact not in the input.

Provider call (`RecommendationProvider`): Spring AI `BedrockProxyChatModel` (Converse API) with `DefaultCredentialsProvider` (the AWS default chain: environment variables, profile/SSO, or an attached IAM role; no key is read from application properties), region from `AWS_REGION`, model or inference-profile ID from `BEDROCK_MODEL_ID`, `temperature` 0.0, `maxTokens` from `BEDROCK_MAX_TOKENS` (default 600), connect timeout 5 s, read timeout 25 s, one attempt (no retry). If the region or the model is blank the bean is a stub that throws `IllegalStateException`, so the outcome is `PROVIDER_FAILURE` (fails closed). A Markdown fence around the JSON (` ``` `) is stripped before validation (`stripFence`); everything else is checked strictly.

## Expected model output

```json
{ "items": [ { "code": "HD-HEALTH-001", "rank": 1, "suitability": "HIGH", "reason": "TYPE_MATCH",
               "rationale": "A 12 month health plan that matches the preferred product type for this age band." } ] }
```

## Allowlist validation (`Ranking.validate`)

Validation has two tiers. **Structural violations reject the whole response** (`INVALID_OUTPUT`); **per-item verification drops only the offending item**.

Structural (any failure = reject all):

1. Output is non-null and at most 4096 characters (after fence stripping).
2. It parses as a single JSON value with no trailing tokens and no duplicate keys (strict `ObjectMapper`).
3. The root is an object with exactly one property, `items`, an array of 1 to 3 elements.
4. Each element is an object with exactly five properties: `code`, `rank`, `suitability`, `reason`, `rationale`.
5. `rank` is an integer and equals its 1-based position in the array (contiguous from 1).
6. `code` is a string in the candidate allowlist; no repeated codes.
7. `suitability` is `HIGH` or `MEDIUM`; `reason` and `rationale` are strings; `reason` is one of the four enum values.

Per-item verification (failure = the item is **dropped**; surviving items are renumbered 1..n in their original order; if none survive the outcome is `INVALID_OUTPUT`):

| Check | Accepted only if |
| --- | --- |
| `reason` is true for the real product facts | `TYPE_MATCH`: candidate type equals the requested `type`. `TERM_MATCH`: candidate term equals the requested term. `GOAL_MATCH`: candidate type is in `goalTypes`. `ELIGIBLE`: always |
| `rationale` format | After trimming, matches `[A-Za-z][A-Za-z0-9 ,.;:'()&/-]{19,199}` (20 to 200 characters, plain text, no line breaks) |
| No promissory wording | No whole-word `guarantee`, `guarantees`, `guaranteed`, `assured`, `risk-free`/`risk free`, `return`, `returns`, `cheapest`, `best` (case-insensitive) |
| Numbers grounded | Every number of up to 4 digits equals a term length from the request or candidates (in months, or in whole years when the term is a multiple of 12) or a number in the age band |

The rationale stored and shown is therefore **model-written prose** that passed these rules (earlier versions stored fixed server-side templates). It is a constrained sentence, not a verified claim of suitability. Product name, premium and sum insured in responses come from PostgreSQL.

Before saving, `RecommendationStore.record` re-runs the candidate query in the same transaction; if any chosen product is no longer a candidate the outcome becomes `STALE` and no items are stored.

## Response

```json
{
  "id": 6002,
  "outcome": "SUCCESS",
  "createdAt": "2026-11-20T05:00:00Z",
  "items": [
    {
      "id": 7003, "productId": 202, "code": "HD-HEALTH-001", "name": "HealthDekho Family Health",
      "type": "HEALTH", "termMonths": 12, "frequency": "YEARLY", "premium": "18000.00",
      "sumInsured": "1000000.00", "rank": 1,
      "rationale": "A one year family health cover that matches the preferred product type and term.", "suitability": "HIGH", "selected": false
    }
  ]
}
```

Values are illustrative (they follow the V11 demo ids; the `rationale` text is an example of model-written prose, and the V11 rationale text is hand-written seed data). `GET /api/v1/recommendations/{id}` returns the same shape for an owned id.

## Outcomes

| Outcome | When | Items stored | HTTP |
| --- | --- | --- | --- |
| `SUCCESS` | At least one item verified and candidates unchanged | 1 to 3 | 201 |
| `EMPTY` | No eligible candidates; model not called | none | 201 |
| `PROVIDER_FAILURE` | Region or model not configured, or an exception or timeout from Bedrock (credentials missing, access denied, throttling, wrong model ID) | none | 503 |
| `INVALID_OUTPUT` | Structural violation, or every item failed verification | none | 503 |
| `STALE` | Chosen product no longer eligible at save time | none | 409 |

Not an outcome: when the customer already has the daily limit of requests (`healthdekho.ai.daily-limit`, env `AI_DAILY_LIMIT_PER_CUSTOMER`, default 20) in the preceding rolling 24 hours, the service answers **429** (`Daily recommendation limit reached. You can still register from the catalog.`) **before any provider call** and writes no row. The count is of `ai_recommendation_request` rows (all outcomes) for the customer; it is a per-customer cost control, not a rate limiter across customers.

503 body detail: `Recommendations are temporarily unavailable. You can still register from the catalog.` The failure log line records only the exception class name (`Recommendation provider failure: <SimpleName>`); provider text and exceptions are not logged or returned. Catalog, registration, payment and search keep working without AI.

## Audit tables (V2)

`ai_recommendation_request`: `id`, `customer_id`, `calculated_age` (0..125), `prompt_context` (JSONB object), `model` (`bedrock:<BEDROCK_MODEL_ID>`, or `unconfigured` when the model ID is blank), `prompt_version` (`bedrock-rank-v2`), `created_at`, `outcome` (CHECK on the five values). Index `(customer_id, created_at DESC, id DESC)`.

`ai_recommendation_item`: `id`, `request_id`, `product_id`, `rank` (1..3), `rationale`, `suitability` (`HIGH`/`MEDIUM`), `selected_for_registration`; unique `(request_id, product_id)` and `(request_id, rank)`.

Every attempt that reaches the candidate query, including failures, writes one request row (a 400 for an out-of-range date of birth and a 429 for the daily limit write none). Only `SUCCESS` rows have items.

## Linking to registration

`POST /policies` and `/policies/preview` accept `recommendationItemId`. `RecommendationStore.verify` requires: item id exists, belongs to a request of this customer with outcome `SUCCESS`, matches the `productId`, and is not selected (otherwise 404, or 409 if already selected). `select` runs inside the registration transaction (`Propagation.MANDATORY`) and sets `selected_for_registration = true` with an atomic conditional update, so one item can create at most one policy.

## Boundaries

- The model has no tools or write access; it only returns ranking JSON.
- Money, dates and eligibility are computed by the server. The rationale sentence is model-written but constrained (see validation); the product facts shown beside it come from PostgreSQL.
- Not present: streaming, conversation memory, embeddings, caching, retries, a cross-customer rate limiter, per-user history listing. The per-customer daily limit is present.
- Demo rows `6001` and `6002` (V11) are hand-seeded history with `prompt_version` `rec-v1` and model `configured-chat-model/deployment-v1`; they are not live provider output and predate prompt version `bedrock-rank-v2`.

## Verification status (2026-11-24)

| Claim | Evidence |
| --- | --- |
| Bedrock Converse adapter builds the prompt and parses output | `BedrockAdapterTest` (4 tests, stubbed `BedrockRuntimeClient`, no network) |
| Validation, daily limit, drop-and-renumber, fail-closed | `RecommendationServiceTest` (21 tests) |
| Provider unconfigured gives 503 and a `PROVIDER_FAILURE` audit row against real PostgreSQL | `PostgresIntegrationTest` (needs `TEST_DB_URL`) |
| Live Bedrock call | `BedrockLiveSmokeTest` (opt-in: `RUN_AI_SMOKE=true`, `AWS_REGION`, `BEDROCK_MODEL_ID`); `tests/demo-acceptance.mjs` with `TEST_EXPECT_AI=true` against the built jar on a fresh PostgreSQL 18 with `apac.amazon.nova-lite-v1:0` in `ap-south-1`: PASS (recommendation items were open catalog products; the first was registered from its recommendation item and flagged `selected`). `global.anthropic.claude-haiku-4-5-20251001-v1:0` also answered a Converse probe |
| Not verified | Any AWS deployment, IAM role or task role credentials, Bedrock guardrails, cost or latency under load, quality of rationales beyond the rules above |
