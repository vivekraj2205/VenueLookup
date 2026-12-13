# ADR 0009: Booking wall-clock dates use a configured default zone

- Status: Accepted
- Date: 2026-12-13

## Context

The frontend submits a calendar date and local `HH:mm` times. These represent venue-local wall-clock time, not UTC instants. A global default is needed for validating whether a date is today or later.

## Decision

Persist `LocalDate` and `LocalTime` values as venue-local wall-clock fields. Inject a UTC `Clock` and derive "today" using the configured `BOOKING_DEFAULT_ZONE`; default to `America/Chicago`, matching the current Texas demo catalog. Do not call `LocalDate.now()` without the injected clock in domain or service code.

Per-venue timezone selection and daylight-saving transition policy are deferred. The current wall-clock model does not distinguish repeated times during a daylight-saving fall-back and does not model a venue's own timezone if it differs from the configured default.

## Consequences

Tests can fix the injected clock and zone deterministically. Deployments outside the sample market must configure the default booking zone. A future timezone migration should associate venues with IANA zone IDs before expanding the catalog across regions.
