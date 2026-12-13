# ADR 0008: Accepted booking conflicts are database-enforced

- Status: Accepted
- Date: 2026-12-13

## Context

Application-level availability checks can race: two pending requests may both appear free and be accepted concurrently. Pending requests themselves should not reserve a slot.

## Decision

Enable PostgreSQL `btree_gist` and add a partial GiST exclusion constraint over venue ID and the half-open local-wall-time range for rows with `ACCEPTED` status. Check availability before an acceptance for a useful response, but treat the exclusion constraint as the final source of truth. Map SQLSTATE `23P01` to HTTP 409 with field code `slot_unavailable`.

Do not auto-reject other pending requests when one is accepted. Keep those requests pending; owner-facing rows expose `conflictsWithAccepted` so an owner can decide whether to reject or leave them pending. If a later acceptance races with an existing accepted row, return 409 and leave that request pending.

## Consequences

The guarantee holds across threads, processes, and application instances that share this PostgreSQL database. The extension is provided by the official PostgreSQL 17 Alpine image used by Testcontainers. Accepted bookings use `[start,end)` semantics: one booking may start exactly when another ends.
