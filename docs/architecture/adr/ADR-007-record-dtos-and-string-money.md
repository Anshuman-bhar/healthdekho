# ADR-007: Java record DTOs, money as strings, injected business clock

- **Status:** Accepted (retroactive; implemented)
- **Date recorded:** 2026-11-24. The original decision date was not recorded; the implementation preceded this ADR.
- **Provenance:** reconstructed from `Contracts`, `Rules`, `HealthDekhoApplication` and the frontend.

## Context

Financial values and dates cross a Java, JSON, JavaScript and PostgreSQL boundary. Binary floating point would corrupt money, and "today" decides penalties, maturity and eligibility, so it must be deterministic in tests.

## Decision

- Public contracts are Java **records** (`core.Contracts`, nested records in `IdentityController` and `RecommendationController`). They are separate from JPA entities, which are package-private.
- Money in responses is a **string with exactly two decimals** (`Rules.money` uses `RoundingMode.UNNECESSARY`, so an unexpected scale fails loudly). The database uses `NUMERIC(19,2)`; the penalty uses `BigDecimal` with HALF_UP. The SPA prefixes the string with the rupee sign and does no arithmetic.
- Request amounts are `BigDecimal` validated with `@DecimalMin("0.01")` and `@Digits(integer=17, fraction=2)`; the SPA sends the outstanding amounts it received as strings.
- Dates are ISO `LocalDate`; instants are ISO-8601.
- A `Clock` bean in zone `app.business-zone` (default `Asia/Kolkata`) is injected wherever "today" is needed. The SPA also hard-codes `Asia/Kolkata` for its default start date (`shared.jsx`), which can disagree with a changed `BUSINESS_ZONE`.
- Errors use Spring `ProblemDetail` (`spring.mvc.problemdetails.enabled=true`); services throw `ResponseStatusException` with 400, 404, 409 and 503 as documented in `docs/model/api-contract.md`. No custom error fields exist.

## Consequences

- Clients cannot submit prices or totals; the server is authoritative for money and dates.
- Tests can fix the business date by supplying a `Clock`.
- The list of enum values (frequency, payment method, product type, status) is repeated in Java, SQL CHECKs and the SPA; changing one requires changing the others.
- Error responses are not uniform for 401 (empty body from Spring Security) versus ProblemDetail elsewhere.

## Evidence

`core/Contracts.java`, `core/Rules.java`, `HealthDekhoApplication.java`, `application.properties`, `frontend/src/shared.jsx`, `frontend/src/api.js`.
