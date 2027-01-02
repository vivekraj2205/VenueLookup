# Frontend integration mapping

The frontend remains localStorage-backed and does not call this API. This document maps the existing frontend venue and booking contracts to the backend for a later, separately scoped integration.

## Venue fields

| Frontend `Venue` field | API field / behavior | Notes |
|---|---|---|
| `id` | `id` | Frontend seed IDs such as `v1` become backend UUIDs. Do not rely on seed IDs after integration. |
| `name` | `name` | Same meaning. |
| `city` | `city` | Search accepts a city fragment. |
| `state` | `state` | Two-letter state code. |
| `address` | `address` | Full street address. |
| `type` | `type` | Venue category/type. |
| `price` | `price` | Decimal monetary value; backend uses `BigDecimal`/`NUMERIC`. |
| `pricing: 'hour' \| 'day'` | `pricing: 'HOUR' \| 'DAY'` | Convert case at the client boundary. |
| `capacity` | `capacity` | Maximum guests. |
| `rating` | `rating` | API value is `null` until reviews exist; frontend currently assumes a numeric rating. Render an unrated state rather than a fabricated score. |
| `reviews` | `reviewCount` | API returns `0` until reviews exist. |
| `image` | `image` and `images[0].url` | The single image is the primary image; use the ordered `images` list for galleries. |
| `amenities` | `amenities` | Validated against the canonical 11-item vocabulary. |
| `description` | `description` | Same meaning. |
| `verified` | `verified` | Same meaning. |
| `discount` | `discount` | Optional in the frontend; API returns a decimal, including zero. |
| `indoor` | `indoor` | `false` represents outdoor-only in the current search filter. |
| `ownerId` | Not included in public responses | Use the authenticated `/api/v1/auth/me` identity and owner-only endpoints; do not infer ownership from a client-provided ID. |
| `status` | `status` only in owner/admin DTOs | Public search and detail expose approved listings only. Owner endpoints return each listing's status and rejection reason. |
| No frontend field | `eventTypes` | Backend stores explicit owner-selected event support. The dev seed derives it using the frontend's current `supportsEvent` rules. |
| No frontend field | `priceEstimate` | Backend's deterministic estimate matches the current four-hour hourly / one-day daily assumption, cleaning fee, service fee, discount, and rounding. |

`VenueResponse` is the public read DTO. Owner/admin responses wrap it with moderation status and rejection reason. Do not deserialize JPA entities.

## Search, pagination, and detail

`GET /api/v1/venues` accepts `city`, `event`, `guests`, `budget`, `space` (`indoor` or `outdoor`), repeated `amenities` parameters (all are required), `sort` (`recommended`, `price-asc`, `price-desc`, `rating`), `page` (zero-based), and `size` (default 20, maximum 50). This legacy demo-compatible budget compares a USD-style estimated total, not the raw hourly rate to a daily rate. It is a legacy estimate and must not power hosted pilot budget matching. Explicit `country=US` restricts list/detail to classified US listings and rejects this estimate-based budget parameter.

Search returns a `PageEnvelope`:

```json
{
  "content": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0,
  "hasNext": false
}
```

The current frontend expects an array; an eventual API client must read `content` and provide pagination UX. `GET /api/v1/venues/{id}` returns the same venue fields with its ordered image gallery and price estimate. Unapproved listings return 404 on public detail.

### Search-first pilot

Use `GET /api/v1/venues/shortlist` and `/shortlist/candidates` under the
same API prefix, with guestCount, city, layout, catering and optional
structured event, space, amenities and `budgetUsdCents` (integer USD cents); US state code is required in the customer UI, city optional. Legacy unclassified city-only callers do not receive US rows.
The pilot sends no raw event description. The response echoes
`budgetLimitUsdCents` and includes optional `budgetFloor`
(`minimumTotalUsdCents`, `currency:USD`, `sourceUrl`, `reviewedOn`). Only a current
unconditional reviewed minimum above the requested limit is excluded;
unknown or lower/equal floors are not proof of affordability. No legacy
price or conversion is used. The optional local model only reranks eligible
candidates and never overrides those hard filters. The expanded endpoint is
bounded to 90 eligible rows with a one-row overflow probe, returns `truncated`,
and must be treated as a bounded pool, not a global top five. Score all returned
rows or fall back to keyword ranking for the whole pool; never combine partial
AI scores with unscored rows. Precomputed exact-text vectors keep live inference
bounded at 30 uncached venue embeddings.

## Booking fields

| Frontend `Booking` field | API field / behavior | Notes |
|---|---|---|
| `id` | `id` and `reference` | `id` is a UUID used for API routes; `reference` is the short human-readable value such as `VL-7K2P9Q`. |
| `venueId` | `venueId` | UUID in requests and responses; frontend seed IDs such as `v3` are not stable identifiers. |
| `venueName` | `venueName` | Returned in booking responses. |
| `date`, `start`, `end` | `date`, `start`, `end` | Local calendar date and venue-local `HH:mm` wall-clock values. Overnight requests are not supported. |
| `guests`, `event`, `message` | `guests`, `event`, `message` | Event type must be explicitly supported by the venue. |
| `total` | `estimatedTotal` | Computed by the server from venue pricing and requested duration; never send a client-calculated amount. |
| `deposit` | `estimatedDeposit` | Non-binding 25% estimate, rounded to whole currency. It does not represent a payment due or payment state. |
| `customer`, `customerEmail` | `customer: { id, displayName, email }` | Nested customer details are returned only to the venue owner and admins. Customers do not receive another user's data. |
| `ownerId` | Not included | Derived from the venue-owner relationship and enforced server-side. It is not accepted from the client. |
| `status` | `status` | Same uppercase status values. Role-specific transition rules are listed below. |
| `createdAt` | `createdAt` | Server-generated UTC timestamp; the frontend's sample date is not used as a server timestamp. |
| No frontend field | `decidedAt`, `decisionReason` | Decision metadata is set by the server. |
| `payment` | No backend equivalent | Simulated deposit success/failure remains local-only. There is no payment processing or payment status in the API. |

Booking endpoints:

- `POST /api/v1/bookings` creates a pending request for a customer. The server validates venue approval, date/time, capacity and supported event, then computes the estimate.
- `POST /api/v1/bookings/{id}/accept`, `/reject`, `/cancel`, and `/complete` apply the status matrix. Reject/cancel may include an optional reason of up to 500 characters.
- `GET /api/v1/bookings/mine`, `GET /api/v1/owner/bookings`, and `GET /api/v1/admin/bookings` return the existing `PageEnvelope`, newest-first, with an optional status filter. Owner lists may also filter by `venueId`.
- `GET /api/v1/bookings/{id}` is visible only to that booking's customer, venue owner, or an admin.
- `GET /api/v1/venues/{id}/availability?from=&to=` returns accepted date/time ranges only, without booking IDs or personal information. The inclusive range may contain no more than 31 calendar dates.

### Booking status transition matrix

| Current status | Next status | Allowed actor |
|---|---|---|
| `PENDING` | `ACCEPTED` or `REJECTED` | Venue owner or admin |
| `PENDING` | `CANCELLED` | Booking customer or admin |
| `ACCEPTED` | `CANCELLED` or `COMPLETED` | Admin only |
| `REJECTED`, `CANCELLED`, or `COMPLETED` | Any | No further transitions |

Only `ACCEPTED` requests reserve a time slot. Pending requests may overlap; if one overlapping pending request is accepted, other requests remain pending, are marked `conflictsWithAccepted` in owner-facing responses, and receive `409 slot_unavailable` if later accepted. The database exclusion constraint is the concurrency-safe source of truth. See [ADR 0007](adr/0007-booking-request-lifecycle.md), [ADR 0008](adr/0008-accepted-booking-conflicts.md), and [ADR 0009](adr/0009-booking-wall-clock-timezone.md).

## Writes and unimplemented frontend data

Owner listing creation/update uses `POST`/`PUT /api/v1/owner/venues`; images use multipart upload with required `altText`, plus dedicated reorder/delete routes. Owners list their own venues and resubmit rejected listings. Admin moderation is under `/api/v1/admin/venues`.

The frontend `Booking` records have a backend equivalent, but the live frontend still uses its own localStorage copies and demo role switching. Do not mix those simulated records or payment states with authenticated API data. Saved-venue browser state, comparison state, and planner scores remain local-only. This API has no review records, so ratings and review counts must stay unset/zero.

### Private owner workspace (isolated build)

Build with `VITE_OWNER_MODE=1 VITE_PUBLIC_BASE=/ VITE_ENQUIRY_API_ORIGIN=https://owner.example.test npm run build`.
Serve only the generated `dist-owner` from the configured private HTTPS origin, with the
same-origin API reverse proxy and no-store/noindex headers. Do not combine with
customer, operator, or semantic builds. Replace the example host with the actual
authorized private origin. The UI checks the authenticated OWNER role on login
and /auth/me; the backend still enforces role and resource ownership on each call.

Invited owners can sign in, list their own records, submit a US venue, edit, resubmit
a rejected listing, upload authorized images, and view separately consented
event requests. Owner rate/discount fields are claims required by the existing
write DTO, not verified quotes or independently reviewed minimum spend. The
customer budget matcher continues to use only current verified USD floors.
Unclassified legacy rows cannot be edited through this workspace. Image order and
deletion remain API-only (the list response does not expose image database IDs).
Owner registration is an operator-controlled invitation procedure; no open
registration, fake role switch, customer contact details, messaging or booking.
The workspace clears memory on sign-out/pagehide, requests are not automatically
retried, and failed writes require reloading the server record.

For disposable local verification, run `OWNER_BROWSER_SMOKE=1` with
`backend/ops/rehearse-backup.sh` after building the owner workspace for
`https://127.0.0.1:18765` and providing the same test-only PostgreSQL/JDK/Chromium
prerequisites as the customer smoke. This exercises the owner browser through
a same-origin HTTPS proxy with actual Spring Boot and TLS PostgreSQL on
synthetic data; it exits before the backup run because it changes fixture counts.

### Private administrator workflow

The existing isolated `VITE_OPERATOR_MODE=1` build also provides pending
listing moderation and internal enquiry review. Sign-in checks the admin role
with both login and `/auth/me`; server-side role and resource checks still apply.
Load a pending listing and inspect its exact content, including same-origin
authorized image previews (object URLs are revoked when leaving a snapshot).
Approval/rejection uses `GET/POST /api/v1/admin/venues/{id}/moderation` and the
inspected SHA-256 revision, not a blind listing ID. Owner writes and decisions
lock the listing row. Stale snapshots require reinspection; only explicit US
listings can be approved from this workflow. Rejection requires an owner-visible
reason. Approval does not verify claims, room ownership or availability.

For independently verified owner mapping, inspect an approved US venue's
capacity/catering snapshot, confirm the exact association outside the app,
and use the recipient verification control. The new guarded
`PUT /api/v1/admin/venues/{id}/fit-facts/recipient` compares the exact current
listing under lock; revocation removes consented owner access. Evidence
publication remains a separate review. Never automatically fetch source links.

Load pending internal enquiries and select an exact request. The administrator
can mark source-backed fit checked, or needs confirmation. The backend rechecks
current evidence and refuses conflicting or stale decisions; no availability
or quote is confirmed. Customer permission remains separate before an owner can
view event details. No customer contact or booking data is shown or sent.

Run `ADMIN_BROWSER_SMOKE=1` with the disposable backup rehearsal prerequisites
and operator build configured for `https://127.0.0.1:18765`. This separate run
uses synthetic records; it creates and modifies fixtures, so it exits before
backup counts. It covers stale moderation rejection, authenticated image
preview, reject/resubmit/approve, guarded recipient verification, source facts,
review dispositions, customer consent and recipient revocation.

The pre-existing privileged approve/reject and recipient endpoints remain for
legacy operator tooling; the browser uses only the guarded paths above. The
public pilot should not expose legacy admin write routes through its public
customer origin. Restrict those routes at the private operator edge and migrate
remaining operational callers before production launch.
