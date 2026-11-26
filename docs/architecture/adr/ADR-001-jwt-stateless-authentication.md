# ADR-001: Stateless HS256 JWT authentication with an in-memory client token

- **Status:** Accepted (retroactive; implemented)
- **Date recorded:** 2026-11-24. The original decision date was not recorded; the implementation preceded this ADR.
- **Provenance:** reconstructed from the code. Rationale below is inferred from the plan and code, not from contemporaneous notes.

## Context

Customers must sign in and then access only their own data. The plan asked for BCrypt, short-lived signed JWTs, an in-memory client token, signature, issuer, audience and expiry validation, and keys from environment configuration.

## Decision

- `POST /api/v1/auth/login` checks email and password with `BCryptPasswordEncoder` (a dummy hash is compared for unknown emails to keep timing similar) and issues a JWT signed **HS256** with Nimbus: issuer `healthdekho`, audience `healthdekho-customer`, subject = customer id, `iat`, `exp` = now + **30 minutes**.
- The signing key is `app.jwt-key` from env `JWT_KEY`: Base64, at least 32 bytes, no default. Startup fails otherwise.
- The API is a Spring Security OAuth2 resource server: stateless sessions, CSRF disabled, `anyRequest().authenticated()` except login. The decoder enforces HS256, issuer, audience and expiry.
- Controllers take the owner from `jwt.getSubject()`; no customer id is accepted from clients.
- The SPA stores the token in a module variable (`frontend/src/api.js`), never in localStorage or cookies; a 401 on an authenticated call fires a `session-expired` event.
- The login response carries `Cache-Control: no-store`. CORS allows one configured origin.

## Consequences

- No server session store; horizontal scaling needs only the shared key.
- A reload or expiry forces re-login (accepted). No refresh token, logout endpoint or revocation: a stolen token is valid until expiry, and a deactivated customer keeps a valid token (core endpoints then return 404, `/me` returns 401).
- HS256 means every verifier holds the signing key; moving to a managed identity provider (asymmetric keys) would need a new ADR.
- There is no login rate limiting or lockout in the code.

## Evidence

`identity/SecurityConfiguration.java`, `IdentityService.java`, `IdentityController.java`; `frontend/src/api.js`; `application.properties` (`app.jwt-key`, `app.frontend-origin`).
