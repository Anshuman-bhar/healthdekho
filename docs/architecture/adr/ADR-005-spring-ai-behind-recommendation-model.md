# ADR-005: Spring AI behind a `RecommendationModel` port with allowlist validation

- **Status:** Accepted (retroactive; implemented). The port and validation decision stands; the provider adapter was **changed from OpenAI-compatible to Amazon Bedrock Converse on 2026-11-24** (see ADR-008) and the output contract moved to v2 (model-written rationale).
- **Date recorded:** 2026-11-24. The original decision date was not recorded; the implementation preceded this ADR. Updated 2026-11-24 after the Bedrock change.
- **Provenance:** reconstructed from `ai/*` and `V2__recommendation_audit.sql`. Details of the contract are in `docs/model/ai-schema.md`.

## Context

Customers should get explainable product suggestions, but generated text must never become an invented product, a financial fact or a database write. The plan required a dedicated Spring AI adapter, no AI access to write APIs or money calculations, candidate filtering before the model, validation against an allowlist, distinct failure outcomes, model calls outside DB transactions, and non-AI features working without credentials.

## Decision

- `ai.RecommendationModel` (`String rank(String safeContext)`) is the only thing the service knows about the provider. `ai.RecommendationProvider` is the adapter: Spring AI **1.1.0** `BedrockProxyChatModel` (Converse) with the AWS default credentials chain, region from `AWS_REGION`, model or inference-profile ID from `BEDROCK_MODEL_ID`, `temperature` 0.0, `maxTokens` from `BEDROCK_MAX_TOKENS` (default 600), 5 s connect and 25 s read timeouts, one attempt; bean is `@Lazy`. With a blank region or model it returns a stub that throws (fail closed). Originally this adapter was `OpenAiChatModel` with `AI_BASE_URL`, `AI_MODEL`, `AI_API_KEY`; those no longer exist.
- Candidates (active, age-eligible, not currently owned) are computed in SQL before the call. The empty set short-circuits (`EMPTY`) without calling the model. A per-customer daily limit (default 20 per rolling 24 h) is enforced before any provider call (HTTP 429).
- The model receives only `{type, termMonths, goalTypes, ageBand, candidates[{code,type,termMonths}]}` as JSON (no DOB or exact age) and must return JSON `{"items":[{code,rank,suitability,reason,rationale}]}`. `reason` is an enum checkable against server facts; `rationale` is one constrained sentence.
- `Ranking.validate` enforces strict shape (size, field set, contiguous ranks, allowlisted unique codes, `HIGH`/`MEDIUM`, known reason enum); a structural violation rejects the whole response. An item whose reason is false for the real product facts, or whose rationale breaks the format, wording (no guarantee/return/best-style claims) or number-grounding rules, is dropped and the rest renumbered; none left means `INVALID_OUTPUT`. The stored rationale is therefore model-written prose, not a fixed server template.
- No transaction is open during the call (`RecommendationService` is deliberately not `@Transactional`). Persistence happens afterwards in one transaction in `RecommendationStore.record`, which re-checks candidates and records `STALE` if they changed.
- Every attempt that reaches the candidate query is audited with one of `SUCCESS`, `EMPTY`, `PROVIDER_FAILURE`, `INVALID_OUTPUT`, `STALE`. Failures return 503 (stale: 409) with a generic message; raw provider text is not logged or returned, and the failure log line carries only the exception class name.
- The recommendation module implements `core.RecommendationSelection`; registration verifies and consumes an item in the policy transaction.

## Consequences

- A hallucinated code, extra field or wrong rank rejects the response rather than repairing it, so some provider replies produce a 503; only a markdown fence is stripped before validation.
- Swapping the provider meant writing another `RecommendationModel` adapter; services and audit stayed unchanged. The validation and prompt contract did change (v1 to v2) to allow model-written rationale.
- Prompt context is small, so recommendation quality is limited to type, term, goal word matches and age band; it does not use DOB, income or health data by design. Rationale text is plausible prose that passed rules, not a verified suitability assessment.
- Tests: `RecommendationServiceTest` (21, stubbed model), `BedrockAdapterTest` (4, stubbed `BedrockRuntimeClient`, no network), `BedrockLiveSmokeTest` (opt-in live call), and `PostgresIntegrationTest` (provider unconfigured gives 503 with an audit row). The earlier OpenAI-era `RecommendationAdapterTest` and `RecommendationProviderSmokeTest` sources no longer exist.

## Evidence

`ai/RecommendationModel.java`, `RecommendationProvider.java`, `RecommendationService.java`, `Ranking.java`, `RecommendationStore.java`, `RecommendationController.java`; `pom.xml` (`spring-ai-bedrock-converse`, BOM 1.1.0).
