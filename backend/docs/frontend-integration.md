# Frontend integration mapping

The frontend remains localStorage-backed and does not call this API. This document maps the existing frontend venue contract to the backend for a later, separately scoped integration.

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

`GET /api/v1/venues` accepts `city`, `event`, `guests`, `budget`, `space` (`indoor` or `outdoor`), repeated `amenities` parameters (all are required), `sort` (`recommended`, `price-asc`, `price-desc`, `rating`), `page` (zero-based), and `size` (default 20, maximum 50). Budget compares the estimated total, not the raw hourly rate to a daily rate.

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

## Writes and unimplemented frontend data

Owner listing creation/update uses `POST`/`PUT /api/v1/owner/venues`; images use multipart upload with required `altText`, plus dedicated reorder/delete routes. Owners list their own venues and resubmit rejected listings. Admin moderation is under `/api/v1/admin/venues`.

The frontend `Booking` type, booking status transitions, simulated payment state, saved-venue browser state, comparison state, and planner scores have no backend equivalents in this milestone. They remain local-only; do not route those flows to catalog or moderation endpoints. This API has no review records, so ratings and review counts must stay unset/zero.
