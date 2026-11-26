# ADR-004: Idempotency keys and immutable ledger for premium payments

- **Status:** Accepted (retroactive; implemented)
- **Date recorded:** 2026-11-24. The original decision date was not recorded; the implementation preceded this ADR.
- **Provenance:** reconstructed from `PolicyController`, `LedgerService`, `PolicyRecords.Payment` and `V1__core.sql`.

## Context

Network retries must not double-charge, a batch must succeed or fail as a whole, and posted payments must not change.

## Decision

- `POST /api/v1/policies/{number}/payments` requires an `Idempotency-Key` header matching `[A-Za-z0-9._:-]{1,128}` (otherwise 400).
- The server computes a fingerprint: SHA-256 hex of `policyId|method|installmentId:amount` entries sorted by installment id, amounts formatted with 2 decimals.
- Each batch item becomes one `premium_payment` row carrying `request_key` and `fingerprint`; `UNIQUE(customer_id, request_key, installment_id)` prevents duplicate rows. There is no separate idempotency table.
- On a request, the service looks up rows for the same customer and key. A match with the same fingerprint returns the stored receipts (HTTP 201 again, nothing written). A different fingerprint is 409.
- The service takes the customer row lock first (so the same key cannot race on two policies), then locks the installments `PESSIMISTIC_WRITE` ordered by id, validates (no repeated ids, positive amounts, ownership, no overpayment) and posts all rows in one transaction.
- Payment rows are immutable: Hibernate `@Immutable` plus trigger `immutable_payment` that raises on UPDATE or DELETE. Public `reference` is `TXN-HD-<UUID>`; the date is the server's business date.
- The SPA generates one `crypto.randomUUID()` per distinct payload and reuses it for retries of the same payload (`Billing.jsx`).

## Consequences

- A deliberate new partial payment uses a new key and is a new payment, not a duplicate.
- Keys are scoped to the customer and never expire; there is no retention or cleanup.
- The idempotency record lives only as long as its payment rows, so a key that never produced rows (a failed request) is not remembered, which is the desired retry behavior.
- Corrections require a new compensating mechanism; none exists (no reversal endpoint).

## Evidence

`core/LedgerService.java` (`post`, `fingerprint`), `core/PaymentRepository.java` (`findReceiptsByPolicy`, `findReceiptsByKey`), `core/InstallmentRepository.java` (`lockByPolicyAndIds`), `core/PolicyRecords.java` (`Payment`), `db/migration/V1__core.sql` (`premium_payment`, `immutable_payment`), `frontend/src/Billing.jsx`.
