# ADR-003: Penalty rule and fee-first payment allocation

- **Status:** Accepted (retroactive; implemented)
- **Date recorded:** 2026-11-24. The original decision date was not recorded; the implementation preceded this ADR. The plan labelled the allocation order "proposed"; the code adopted it.
- **Provenance:** reconstructed from `Rules`, `Installment`, `LedgerService` and `V1__core.sql`.

## Context

Late premiums attract a penalty. The business rules (as given in the plan) are a 10% fee on unpaid principal after an inclusive one-calendar-month grace period, assessed once and not compounding. A rule is also needed for how partial payments settle fee versus principal.

## Decision

- Each installment has `due_date` and `grace_end = due_date + 1 month`. The installment is overdue only when `today > grace_end` and an outstanding balance remains.
- On the first read or payment after `grace_end` with principal remaining, `Installment.assess` sets `penalty_assessed = round_HALF_UP(principal_remaining x 0.10, 2)` and `assessed_on = today`. It never runs again for that installment (`assessed_on` must be null), so later payments or retries cannot create a second fee, and fees never apply to fees.
- A payment amount first reduces the remaining assessed penalty, then principal (`Rules.allocate`). Amounts must be positive and not exceed outstanding (`principal remaining + penalty remaining`).
- Status is derived (`Rules.status`): `PAID`, else `OVERDUE`, else `PARTIALLY_PAID`, else `PENDING`.
- The database backs the rule: `penalty_assessed BETWEEN 0 AND round(premium * 0.10, 2)`, `penalty_paid <= penalty_assessed`, `principal_paid BETWEEN 0 AND premium`, and `assessed_on IS NULL` iff no penalty, otherwise `assessed_on > grace_end`.
- Reference example (README and demo data): Aarav's installment 2 (due 2026-12-20, 750.00 principal remaining) has no fee through 2027-01-20 and a single 75.00 fee from 2027-01-21.

## Consequences

- Reads can write: assessment is persisted by JPA dirty checking inside non-read-only transactions. `LedgerService.history` is read-only and does not assess.
- The fee is fixed at the first assessment date, so it depends on when someone first looks after grace end, not on a scheduled job. Because the base is the principal remaining at that moment, a partial payment before the first post-grace read reduces the fee.
- `Installment` has no `@Version`; correctness relies on the customer lock taken by callers. Any new code path that assesses or pays must take the same lock.
- Fees are not quoted separately before payment; the schedule shows `penaltyRemaining` and `outstanding` and the payment enforces them.

## Evidence

`core/Rules.java` (`fee`, `allocate`, `status`), `core/PolicyRecords.java` (`Installment.assess`), `core/LedgerService.java`, `db/migration/V1__core.sql`, `backend/src/test/java/com/healthdekho/core/RulesTest.java`.
