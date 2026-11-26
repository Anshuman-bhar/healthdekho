# ADR-008: Amazon Bedrock as the AI provider

- **Status:** **Accepted and IMPLEMENTED (2026-11-24)** in the application: Spring AI Bedrock Converse adapter, live-verified from a developer machine. **Not deployed to AWS.** (Previously "Accepted - not yet implemented".)
- **Date recorded:** 2026-11-24 as a forward-looking decision recorded retroactively; implemented later the same day. This supersedes the OpenAI-compatible provider of ADR-005 and the "planned, not implemented" status in earlier notes (PRD FR-2.7, architecture spine).
- **Provenance:** written after the first implementation. Technical facts about Spring AI were checked against Spring AI documentation on 2026-11-24 (reality-check review in `_bmad-output/planning-artifacts/architecture/architecture-healthdekho-2026-11-24/reviews/`, which is point-in-time history and still describes the pre-implementation state).

## Context

The first implementation called an OpenAI-compatible endpoint with an API key. A proposed AWS deployment ([aws-topology.md](../aws-topology.md), proposed, not deployed) would let the model run inside the same cloud account as the backend, with IAM-based access instead of a vendor API key.

## Decision

Use **Amazon Bedrock** (Converse API through Spring AI's Bedrock Converse chat model) as the provider.

- `RecommendationProvider` builds `BedrockProxyChatModel` behind the existing `RecommendationModel` port. `RecommendationService`, the audit tables and every outcome stay; the validation was extended (contract v2, prompt version `bedrock-rank-v2`) so the model also writes a constrained rationale sentence. The strict validation remains the safety boundary regardless of provider.
- **Credentials:** none in the repository, environment files, properties or container images. `DefaultCredentialsProvider` (the AWS default chain: environment variables, profile/SSO, or an attached IAM role) is used.
- **IAM:** the identity needs only `bedrock:InvokeModel` on the chosen model or inference profile (stated in the README; not exercised against a restricted task role, since no role exists).
- **Region and model:** `AWS_REGION` and `BEDROCK_MODEL_ID`, not hard-coded. If either is blank the adapter fails closed (503 plus a `PROVIDER_FAILURE` audit row) while the rest of the application keeps working.
- **Controls:** `temperature` 0.0, `maxTokens` from `BEDROCK_MAX_TOKENS` (default 600), connect timeout 5 s, read timeout 25 s, single attempt, per-customer daily limit (`AI_DAILY_LIMIT_PER_CUSTOMER`, default 20, HTTP 429), failure log line with only the exception class name, audit `model` column `bedrock:<modelId>`.
- **Dependency:** `spring-ai-bedrock-converse` from the `spring-ai-bom` 1.1.0. `spring-ai-openai` and the `AI_API_KEY`, `AI_BASE_URL`, `AI_MODEL` variables were removed; there is no provider-selection property and no second adapter.

## Verified and not verified

| Verified (2026-11-24) | Not verified |
| --- | --- |
| `BedrockAdapterTest` (4, stubbed client, no network), `RecommendationServiceTest` (21), `PostgresIntegrationTest` (provider unconfigured gives 503 and an audit row) | Any AWS deployment, ECS task role, VPC endpoint or IAM policy restricted to one model ARN |
| Live Bedrock: `BedrockLiveSmokeTest` (opt-in) and `tests/demo-acceptance.mjs` with `TEST_EXPECT_AI=true` against the built jar on a fresh PostgreSQL 18, model `apac.amazon.nova-lite-v1:0` in `ap-south-1`: pass (items were open catalog products; first item registered from its recommendation). A `global.anthropic.claude-haiku-4-5-20251001-v1:0` Converse probe also answered | Quality, latency, cost and `INVALID_OUTPUT`/drop rates over many requests; no evaluation was done |
| Credentials from the default chain on a developer machine | Guardrails, throttling behaviour, model-access approval in any other account or region |

## Consequences

- The Bedrock path depends on AWS regional availability, quotas and model access approval.
- Rationale text is model-written; it is constrained (format, banned promissory words, numbers only from the input) but not a verified suitability claim. A reason claim that is false for the real product facts drops the item.
- Local development without AWS configuration keeps working for everything except recommendations, which report 503.
- Spring Boot 3.5 and Spring AI 1.1.0 currency should still be revisited before an AWS deployment (see spine Deferred).

## Alternatives considered

- Stay on an OpenAI-compatible hosted API: worked earlier; required a secret API key and outbound internet from the backend. Superseded.
- Self-hosted model behind an OpenAI-compatible endpoint: keeps data local but adds operations burden.

These alternatives are listed from the earlier README and code; no formal comparison was performed.
