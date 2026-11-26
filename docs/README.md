# HealthDekho Project Knowledge

> **Provenance:** these documents are **retroactive**. The application (backend, frontend, migrations, tests, CI) was implemented first; the documents were produced on 2026-11-24 by reading that code, the README and the implementation plan, and were refreshed the same day after Amazon Bedrock was implemented. They describe what exists, verified from code. **Amazon Bedrock is implemented** (Spring AI Converse; verified by tests and a live call from a developer machine). **AWS deployment, infrastructure code, Secrets Manager and CloudWatch alarms do not exist**; the AWS topology is a **proposal**. The Docker images were built and the Compose stack (PostgreSQL, backend, frontend) was run and tested locally on 2026-11-24, and persistence is Spring Data JPA throughout. Screenshots are raw and not annotated, and CI has not run on GitHub.

## Index

### Audit

- [Capstone readiness audit](audit/capstone-readiness-audit.md): honest complete/partial/missing status, evidence, test results and action plan (2026-11-24).

### Model
| Document | Contents |
| --- | --- |
| [model/domain-model.md](model/domain-model.md) | Concepts, derived values, invariants, state diagrams, discrepancies found between code and README or plan |
| [model/er-diagram.md](model/er-diagram.md) | Mermaid `erDiagram` and constraint list matching migrations V1 and V2 |
| [model/api-contract.md](model/api-contract.md) | Every `/api/v1` endpoint: records, status codes (incl. 429 daily limit, 503), ownership rules |
| [model/ai-schema.md](model/ai-schema.md) | Recommendation contract v2 (`bedrock-rank-v2`): request, prompt context, Bedrock Converse call, two-tier validation, outcomes, audit tables, verification status |

### Architecture
| Document | Contents |
| --- | --- |
| [architecture/c4.md](architecture/c4.md) | C4 context, container and component diagrams (Mermaid) |
| [architecture/aws-topology.md](architecture/aws-topology.md) | **Proposed, not deployed** AWS topology (no IaC, no AWS resources exist) |
| [architecture/adr/](architecture/adr) | Architecture Decision Records (below) |
| [../_bmad-output/planning-artifacts/architecture/architecture-healthdekho-2026-11-24/ARCHITECTURE-SPINE.md](../_bmad-output/planning-artifacts/architecture/architecture-healthdekho-2026-11-24/ARCHITECTURE-SPINE.md) | BMAD architecture spine (invariants AD-1 to AD-12, deferred items) |

### Architecture decision records
| ADR | Decision | Status |
| --- | --- | --- |
| [ADR-001](architecture/adr/ADR-001-jwt-stateless-authentication.md) | Stateless HS256 JWT, in-memory client token | Accepted (retroactive, implemented) |
| [ADR-002](architecture/adr/ADR-002-one-active-policy-partial-unique-index.md) | One ACTIVE policy per customer and product via partial unique index | Accepted (retroactive, implemented) |
| [ADR-003](architecture/adr/ADR-003-penalty-rule-and-fee-first-allocation.md) | Once-only 10% penalty, fee-first allocation | Accepted (retroactive, implemented) |
| [ADR-004](architecture/adr/ADR-004-payment-idempotency-and-immutable-ledger.md) | Idempotency keys and immutable payment ledger | Accepted (retroactive, implemented) |
| [ADR-005](architecture/adr/ADR-005-spring-ai-behind-recommendation-model.md) | Spring AI behind `RecommendationModel` with strict validation (provider now Bedrock) | Accepted (retroactive, implemented; provider updated 2026-11-24) |
| [ADR-006](architecture/adr/ADR-006-flyway-and-demo-profile.md) | Flyway schema and opt-in `demo` profile | Accepted (retroactive, implemented) |
| [ADR-007](architecture/adr/ADR-007-record-dtos-and-string-money.md) | Record DTOs, money as strings, injected clock | Accepted (retroactive, implemented) |
| [ADR-008](architecture/adr/ADR-008-amazon-bedrock-target-provider.md) | Amazon Bedrock (Converse) as the AI provider | Accepted and **implemented 2026-11-24**; live-verified, **not deployed to AWS** |

## Source of truth

The code owns the detail. If a document and the code disagree, the code is right; update the document. Sources: `backend/src/main/java/com/healthdekho/**`, `backend/src/main/resources/db/**`, `frontend/src/**`, `README.md`, `backend/pom.xml`, `compose.yaml`, the Dockerfiles, `.github/workflows/ci.yml`.

## Known issues surfaced while documenting

See [model/domain-model.md#discrepancies](model/domain-model.md#discrepancies) (statuses refreshed 2026-11-24). Highest priority: the database password and JWT key that were literally present in `SETUP_COMPLETE.md` have been removed from the file but **must still be rotated**; the file is not git-ignored.
