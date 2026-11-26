# ADR-002: One ACTIVE policy per customer and product, enforced by a partial unique index

- **Status:** Accepted (retroactive; implemented)
- **Date recorded:** 2026-11-24. The original decision date was not recorded; the implementation preceded this ADR.
- **Provenance:** reconstructed from `V1__core.sql` and `CoreStore`. Code references updated 2026-11-24 after `CoreStore` was replaced by Spring Data repositories; the decision is unchanged.

## Context

A customer must not hold two active policies for the same product, even when two registrations are submitted at the same moment. The plan warned against keying uniqueness to payment status or a moving "current date" index predicate.

## Decision

- `CREATE UNIQUE INDEX one_active_contract ON customer_policy(customer_id, product_id) WHERE coverage_status='ACTIVE'`.
- `coverage_status` has two values, `ACTIVE` and `MATURED`, stored explicitly. `CustomerPolicyRepository.matureElapsed` updates `ACTIVE` rows with `maturity_date < today` to `MATURED` (called from `PolicyService.synchronize`) before every owner-scoped read and before registration checks. Payment status never changes coverage.
- The application also pre-checks (`CustomerPolicyRepository.existsByCustomerIdAndProductIdAndCoverageStatus`, called from `PolicyService.offer`) and returns 409 with `An active policy already exists for this product`, and the catalog (`ProductRepository.findAvailableFor`) hides products with an active policy.
- Registration first takes a pessimistic write lock on the customer row (`CustomerRepository.lockActive`), which serializes one customer's concurrent submissions.
- The policy stores a snapshot of the product terms (code, name, type, term, frequency, premium, sum insured) so catalog edits do not change issued policies.

## Consequences

- The database is the final authority; the app check only improves the error message.
- Maturity transitions are lazy: a policy remains `ACTIVE` in the table until its owner next reads or registers. Anything reading `customer_policy` directly must account for this (the AI candidate query, `CatalogProductRepository.findCandidates`, adds `maturity_date >= today`).
- A constraint violation reaching the index has no custom error mapping; it would surface as a generic server error. The customer lock makes this unlikely for one customer.
- Backdated or far-future start dates are accepted (see domain-model discrepancy 12); this ADR does not cover them.

## Evidence

`db/migration/V1__core.sql` (`one_active_contract`), `core/CustomerPolicyRepository.java` (`matureElapsed`, `existsByCustomerIdAndProductIdAndCoverageStatus`), `core/ProductRepository.java` (`findAvailableFor`), `core/PolicyService.java` (`synchronize`, `offer`, `register`), `core/PolicyRecords.java` (`CustomerPolicy`), `ai/RecommendationRepositories.java` (`findCandidates`).
