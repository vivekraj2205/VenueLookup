# ADR 0001: Stateless short-lived access tokens

- Status: Accepted
- Date: 2026-12-12

## Context

The first authentication milestone needs role-aware API access without session storage or a token database. The application is a single modular monolith, but browser clients may later call it from an independently hosted frontend.

## Decision

Issue signed HS256 JWT access tokens with a 15-minute lifetime. Load the base64-encoded 256-bit signing key from `JWT_SECRET_BASE64`; the application fails startup if it is missing or too short. Do not issue refresh tokens in this milestone. Clients must authenticate again after access-token expiry. Store new user passwords using BCrypt with strength 12; never log credentials or tokens. Register CUSTOMER and OWNER only. Bootstrap an optional ADMIN from `INITIAL_ADMIN_EMAIL` and `INITIAL_ADMIN_PASSWORD` environment variables, requiring both together and hashing the password before persistence. Configure CORS from an explicit origin allow-list.

Apply in-process login throttling after five failed attempts for the same normalized email and remote IP in a fixed 15-minute window. Return RFC 9457 Problem Details with a `login_throttled` code and `Retry-After`; successful authentication clears that key. The in-memory map is capped at 10,000 keys and expired entries are pruned on access. Use the servlet remote address only; do not trust forwarding headers implicitly.

## Consequences

Stateless access tokens keep the first implementation small and make role checks explicit, but a stolen token remains valid until its short expiry. There is no immediate revocation or refresh-token rotation. Login throttling is process-local: it resets on restart, is not shared across multiple app instances, and is bypassable by distributing attempts across instances. Keep edge throttling in place and replace the in-memory limiter with shared storage before horizontal scaling. Rotate the signing secret to invalidate all tokens.
