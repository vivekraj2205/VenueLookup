# ADR 0007: Booking-request lifecycle and estimates

- Status: Accepted
- Date: 2026-12-13

## Context

Booking requests require a server-owned lifecycle and reliable audit history. The existing browser demo defines role-based status transitions and estimates but does not persist requests. Bookings must not imply a payment or confirmed charge.

## Decision

Add a forward-only V4 migration with a unique human-readable reference, decision metadata, and append-only `booking_events`. Enforce valid status transitions in a domain method as well as an audit-table CHECK. Pending requests may be accepted/rejected by the listing owner or an administrator and cancelled by their customer or an administrator. Accepted requests may be cancelled/completed by administrators only. Owner/customer cancellation of accepted requests is deferred until a cancellation policy is defined.

Calculate estimates server-side. Hourly estimates use the actual requested duration (minimum one billable hour), daily venues use their day rate, and the existing cleaning/service/discount and `HALF_UP` rules remain unchanged. The deposit is a non-binding 25% estimate rounded to whole currency. `ACCEPTED` means only that the owner accepted the request; it does not mean payment was made. Do not persist or expose payment state.

At submission require an explicitly supported event type from the catalog. This is intentionally stricter than the frontend's broad category validation because backend venues now persist explicit event support.

## Consequences

The booking record stores the request and a non-binding price estimate, never a client-supplied total or payment result. Each transition and its audit event commit atomically. Legacy V1 rows receive deterministic references during V4 backfill.
