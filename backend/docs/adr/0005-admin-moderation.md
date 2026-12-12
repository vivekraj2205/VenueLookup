# ADR 0005: Admin venue moderation

- Status: Accepted
- Date: 2026-12-13

## Context

Venue submissions require an explicit administrative decision before public display. The V3 schema already holds reviewer metadata and an append-only moderation event table; the API must enforce the existing state machine and preserve the actor and timestamp for each transition.

## Decision

Expose moderation under `/api/v1/admin/venues`, protected by the ADMIN role. The list defaults to PENDING and uses the existing pagination envelope with a maximum page size of 50. Approve and reject are explicit POST actions. Rejection requires a nonblank reason (maximum 1000 characters). Transition operations load the persisted actor from the users feature, mutate the venue through its domain methods, and save an audit event in the same database transaction. Invalid transitions return 409 Problem Details; missing venues return 404.

## Consequences

Only approved venues remain visible through public endpoints. Review operations and their audit records commit or roll back together. The public read model is reused for moderation details without exposing JPA entities or owner account PII. Admin authentication still depends on the existing environment-configured bootstrap or a separately provisioned administrator; no admin is self-registerable.
