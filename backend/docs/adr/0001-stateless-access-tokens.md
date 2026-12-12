# ADR 0001: Stateless short-lived access tokens

- Status: Accepted
- Date: 2026-12-12

## Context

The first authentication milestone needs role-aware API access without session storage or a token database. The application is a single modular monolith, but browser clients may later call it from an independently hosted frontend.

## Decision

Issue signed HS256 JWT access tokens with a 15-minute lifetime. Load the base64-encoded 256-bit signing key from `JWT_SECRET_BASE64`; the application fails startup if it is missing or too short. Do not issue refresh tokens in this milestone. Clients must authenticate again after access-token expiry. Store new user passwords using BCrypt with strength 12; never log credentials or tokens. Register CUSTOMER and OWNER only. Bootstrap an optional ADMIN from `INITIAL_ADMIN_EMAIL` and `INITIAL_ADMIN_PASSWORD` environment variables, requiring both together and hashing the password before persistence. Configure CORS from an explicit origin allow-list.

## Consequences

Stateless access tokens keep the first implementation small and make role checks explicit, but a stolen token remains valid until its short expiry. There is no immediate revocation or refresh-token rotation. Add refresh-token rotation/revocation and distributed login throttling only when deployment/session requirements are known. Until then, apply request throttling at the edge and rotate the signing secret to invalidate all tokens.
