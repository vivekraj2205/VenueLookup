# ADR 0002: Explicit catalog vocabulary and estimate parity

- Status: Accepted
- Date: 2026-12-13

## Context

The frontend currently infers supported events from capacity, amenities, and venue type. The backend needs an owner-selected catalog value and should preserve the current demo's compatibility rules when migrating existing listings. Price comparisons also need to retain the frontend's estimate semantics.

## Decision

Store supported event labels in a normalized `venue_event_types` relation, validated against the eight frontend event categories. V3 seeds existing rows using the current frontend rules: birthdays, baby showers, engagements, and private parties are supported by all venues; weddings require capacity of at least 40 and Parking; corporate events and workshops require Wi-Fi; photoshoots require a matching studio/loft/garden/estate/creative type or Outdoor space. Store canonical amenity labels from the frontend vocabulary and reject other labels.

Implement pricing in a pure `BigDecimal` calculator: hourly venues assume four hours, day venues use one day, cleaning is $85, service is 8% of base, venue discount is applied to base, and each frontend `Math.round` operation is represented by `HALF_UP` to a whole currency unit. Do not infer ratings or reviews from these schema changes; those remain unpopulated.

## Consequences

Explicit event selections can be moderated and searched without recomputing heuristic compatibility. Existing rows preserve their prior frontend support rules at migration time; new listings must select event types explicitly. A nullable `storage_key` preserves pre-existing URL-backed image rows; new uploads will require a generated storage key. Legacy rejected rows receive an explicit unavailable-reason marker because V1 did not record moderation reasons.
