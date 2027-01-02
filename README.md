# VenueLookup

A responsive event-venue discovery prototype built with React, TypeScript, and Vite, with a separate Java/Spring Boot backend foundation.

> **Prototype scope:** The default frontend is a browser-only demo using sample data, local business rules and `localStorage`. An explicitly configured private preview calls the backend for venue shortlist and account enquiry drafts. Demo role selection is not authentication or authorization. The backend provides identity/access, a venue catalog API, and booking-request lifecycle APIs. Payment processing and external AI-model integration are not implemented. The optional backend catalogue preview supports reviewable local text extraction and structured filtering.

## Run locally

Requirements: Node.js 24 and npm. From any directory:

```bash
git clone https://github.com/vivekraj2205/VenueLookup.git
cd VenueLookup
npm ci
npm run dev
```

Open the local URL printed by Vite. Run the focused business-logic tests, lint, and production build with:

```bash
npm test
npm run lint
npm run build
```

## GitHub Pages

The public demo is deployed from the `main` branch by the **Deploy VenueLookup to GitHub Pages** Actions workflow:

<https://vivekraj2205.github.io/VenueLookup/>

The workflow runs on pushes to `main` and can also be started manually from the repository’s **Actions** tab. It installs dependencies, runs lint and the production build, then deploys `dist/` to Pages. The Vite base path is configured for this repository name.

To confirm or change the Pages publishing source in GitHub, open **Settings → Pages → Build and deployment → Source** and select **GitHub Actions**. The project data is demo-only, but Pages makes this site publicly accessible.

## Restricted hosted search-only pilot

This is a separate build, not a runtime role switch or the GitHub Pages demo:

```sh
VITE_PILOT_MODE=1 VITE_PUBLIC_BASE=/ VITE_ENQUIRY_API_ORIGIN=https://api.example.org npm run build
```

Set the actual approved HTTPS API origin. Missing or insecure configuration is rejected. The build contains no demo booking, payment or sample venue flow. Planners can search approved records anonymously; single-use email/role-bound invitation registration, private draft, internal review, optional verified-owner sharing and deletion use the actual API. There is no payment, reservation or live notification. Keyword relevance uses a bounded approved candidate pool. An explicitly enabled hosted build can optionally rank these candidates and suggest an unrecognized event category with local browser MiniLM embeddings, with no external inference API. A suggested category is applied only after explicit confirmation; see the [semantic search guide](research/semantic-search/README.md) for staging, limitations and benchmark results. The default build has no model assets. A separate private operator build can review exact approved room fit facts and USD minimums without manual JSON; see the [operator console instructions](backend/docs/review-operator.md#private-browser-console-optional). Never publish that build to the customer site. The pilot is not a public launch: independent recipient verification, operator-assisted customer recovery, verified catalogue onboarding and hosting/backup gates require operational validation. See [hosted pilot](backend/docs/hosted-pilot.md) and [review operator guide](backend/docs/review-operator.md).

## Demo walkthrough

1. Use **Explore** or the homepage search to filter seeded venues by city, occasion, guest capacity, budget, and amenities. Sort by recommendation, price, or rating.
2. Open a venue to inspect its details and live price estimate; save it or add it to comparison.
3. Use **Venue shortlist** to extract supported event, city, guest count, budget, and amenity terms from a natural-language request. Edit the extracted preferences and view ranked matches. The shortlist uses deterministic keyword rules and returns up to five results. Unsupported policies and unconfirmed pricing or availability are not treated as verified. No language model is connected. Under the shortlist, select a venue to save a local enquiry draft with an event date and guest count. The form requires explicit consent to save on this device, shows a reference, and lets you delete the draft. It collects no contact information, makes no network submission, and does not reserve a venue.
4. Open **Dashboard** as the customer and submit a booking request from a venue detail page. The customer flow validates date, time range, and capacity, then saves the request locally.
5. Switch to **Venue owner** using the account menu, review and accept/reject eligible requests, or submit a new venue for moderation.
6. Switch to **Platform admin** and approve or reject pending venue listings.
7. Switch back to **Event planner** to check the booking and run a simulated deposit success or failure after an owner accepts it.

The role picker displays the sample identities: `alex@demo.com`, `jordan@demo.com`, and `admin@demo.com`. Frontend demo role switching uses no passwords and is not authentication. Seeded venue, booking, saved-space, role, and comparison state is stored in this browser under `venue-lookup-*` local-storage keys. Clearing those keys restores the original sample state.

## What is implemented

- Responsive marketplace landing page, venue cards, detail dialog, seeded venue imagery, pricing estimate, and amenity details.
- Backend-style search behavior implemented locally: city, event compatibility, capacity, budget, required amenities, and sorting.
- Deterministic planner extraction and transparent venue match explanations based on seeded fields.
- Saved venues and up-to-three-venue comparison persisted in local storage.
- Customer booking requests, capacity/date/time validation, booking status tracking, and demo payment success/failure states.
- Venue-owner listing submission and booking request actions; administrator listing moderation.
- Role-specific dashboards, sample activity, responsive layouts, empty states, accessible labels, and inline feedback.

## Known limitations

- The backend currently provides health monitoring, customer/owner registration and login, JWT access tokens, public approved-venue search/detail, owner venue management, admin venue moderation, local/S3-compatible image storage, and the booking-request lifecycle APIs. Payment processing is not implemented; the private enquiry preview is opt-in. Login throttling is in-memory and applies to one application instance only.
- Browser storage is device-local and can be edited by the user; it is not suitable for real user or business data.
- For price comparisons, hourly venues use an assumed four-hour booking and daily venues use one day; estimates include the existing cleaning fee, service fee, and applicable venue discount. These are comparison estimates, not quotes.
- Booking form defaults to the next date on the browser's local calendar. Booking date validation and display use local calendar dates.
- Messaging, reviews, coupons, notifications, payment-provider integration, and full admin/user management are not implemented. Backend availability and accepted-booking conflict checks apply to its API only; the localStorage frontend does not use them.
- Demo payment actions do not move money. Venue photography is loaded from Unsplash and needs an internet connection; the UI still works if an image fails to load.
- Demo account switching is intentionally not an authentication mechanism. Do not deploy this prototype as-is.

## Backend (identity, catalog, moderation, and bookings)

The backend is a Java 21 / Spring Boot 4.2 modular monolith in `backend/`. It exposes `GET /api/v1/health`, customer/owner registration at `POST /api/v1/auth/register`, login at `POST /api/v1/auth/login`, and authenticated identity at `GET /api/v1/auth/me`. Access is stateless with 15-minute JWTs, BCrypt password hashes, role-based authorization support, and an optional environment-configured initial admin. Refresh tokens are not issued; clients must log in again when an access token expires.

Public catalog reads are available at `GET /api/v1/venues` and `GET /api/v1/venues/{id}`. Search supports exact case-insensitive city, explicit event, guest capacity, estimated budget, indoor/outdoor, all-required amenities, sorting, and bounded pagination. Only approved listings are returned. The catalog schema stores explicit event types, the frontend's canonical amenity vocabulary, moderation metadata/audit records, and image storage keys. `PricingCalculator` mirrors the frontend estimate: four assumed hours for hourly venues, one day for daily venues, $85 cleaning, 8% service fee, venue discount, and whole-currency `HALF_UP` rounding.

Owners can create/update their listings, view their own statuses, resubmit rejected listings, upload/reorder/delete images, and address their data through `/api/v1/owner/venues`. Uploads are signature-checked (JPEG/PNG/WebP), limited to 10 MB and 10 images per venue, re-encoded to strip metadata, and served through `/api/v1/images/{storageKey}`. Local filesystem storage is the default. An optional S3-compatible MinIO profile is available for development.

Administrators can browse venues by moderation status at `GET /api/v1/admin/venues` and approve or reject pending listings. Rejections require a reason; every valid status transition records its actor, prior/new status, timestamp, and rejection reason where applicable.

Customers submit requests at `POST /api/v1/bookings`. Owners list their bookings at `GET /api/v1/owner/bookings`; customers use `GET /api/v1/bookings/mine`; admins use `GET /api/v1/admin/bookings`. Booking details are visible only to the customer, the venue owner, or an admin. Owners/admins see the customer's display name and email; customers see the venue name and owner business name. Lists are paginated, newest-first, and optionally filter by status. Owners can accept or reject pending requests, customers can cancel pending requests, and admins can make the transitions documented in [ADR 0007](backend/docs/adr/0007-booking-request-lifecycle.md). Each transition records an audit event. Accepted bookings reserve their venue/time range in PostgreSQL, so concurrent overlapping acceptance attempts cannot both succeed; losing pending requests remain pending and return a conflict on acceptance.

`GET /api/v1/venues/{id}/availability?from=YYYY-MM-DD&to=YYYY-MM-DD` exposes only accepted time ranges for an approved venue, for an inclusive window of at most 31 dates. Booking dates/times are venue-local wall-clock values; the current deployment default timezone is configurable and defaults to `America/Chicago`. Per-venue timezones remain a follow-up.

Booking prices and deposits are server-calculated estimates. Hourly requests use the requested duration (minimum one billable hour); daily venues use their day rate. The estimate uses the existing cleaning fee, service fee, discount, and rounding rules. The 25% deposit is an estimate only: acceptance does not mean payment, and there is no payment integration or backend payment state.

Requirements: Java 21 and Docker Compose. From the repository root, create a local environment file and set a non-empty development-only database password and a random 32-byte Base64 JWT secret in it:

```powershell
Copy-Item .env.example .env
# Edit .env; never commit it. For a random local JWT secret, run:
[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
docker compose up -d
$settings = Get-Content .env | ConvertFrom-StringData
$env:DB_URL = $settings.DB_URL
$env:DB_USERNAME = $settings.DB_USERNAME
$env:DB_PASSWORD = $settings.DB_PASSWORD
$env:JWT_SECRET_BASE64 = $settings.JWT_SECRET_BASE64
Set-Location backend
.\mvnw.cmd -B verify
$env:SPRING_PROFILES_ACTIVE = "dev"
.\mvnw.cmd spring-boot:run
```

The Maven Wrapper downloads Maven on first use. `verify` runs unit and PostgreSQL integration tests; the integration tests skip when Docker is unavailable. With the backend running, check <http://localhost:8080/api/v1/health>.

The `dev` profile seeds all 14 frontend sample venues, demo owner profiles, images, moderation statuses, and the two sample booking requests. It is intentionally not active by default and creates demo accounts with random, unusable passwords stored only as BCrypt hashes. Seeded photos continue to use the frontend's Unsplash URLs; ratings/reviews are not fabricated, the rejected sample receives a synthetic demo-only reason, and sample booking estimates are recalculated by the backend pricing rules. The seeders are idempotent and must not be enabled in production.

For MinIO-backed local image storage, set `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, `S3_ACCESS_KEY`, and `S3_SECRET_KEY` in `.env` (use local-only development values). In a terminal at the repository root, start MinIO and its bucket initializer:

```powershell
Set-Location (git rev-parse --show-toplevel)
docker compose --profile s3 up -d
```

In a second terminal at the repository root, configure the backend and run it with:

```powershell
$settings = Get-Content .env | ConvertFrom-StringData
$env:IMAGE_STORAGE_PROVIDER = "s3"
$env:S3_ENDPOINT_URL = "http://localhost:9000"
$env:S3_BUCKET = $settings.S3_BUCKET
$env:S3_REGION = $settings.S3_REGION
$env:S3_ACCESS_KEY = $settings.S3_ACCESS_KEY
$env:S3_SECRET_KEY = $settings.S3_SECRET_KEY
Set-Location backend
.\mvnw.cmd spring-boot:run
```

Flyway V1 creates users, venue-owner profiles, venues, venue amenities/images, and booking requests. V2 adds user roles and a BCrypt hash column; new accounts never store plaintext passwords. V3 adds event types, moderation data, and image storage keys. V4 adds booking references, decision metadata/audit history, and a PostgreSQL exclusion constraint for accepted-booking overlaps. IDs are UUIDs; monetary values use `NUMERIC`; foreign keys, checks, unique indexes, and query indexes are defined in the migrations. If `INITIAL_ADMIN_EMAIL` and `INITIAL_ADMIN_PASSWORD` are set, startup bootstraps an admin account; keep these values in an environment-specific secret store and never in source control. OpenAPI is available at `/v3/api-docs` and Swagger UI at `/swagger-ui/index.html`.

GitHub Pages remains a static frontend host: pushing this backend does not make the Java API or PostgreSQL available through the Pages URL. The default demo is deliberately not connected to this API; the private preview can be configured separately. CI runs Maven verification, including the PostgreSQL-backed integration suite, on GitHub Actions. Login throttling is process-local and does not coordinate across backend instances; see [ADR 0001](backend/docs/adr/0001-stateless-access-tokens.md).

Known backend gaps: per-venue timezone handling, distributed login throttling, production storage/hosting decisions, payment processing, and frontend integration. The frontend remains localStorage-backed; see [frontend integration mapping](backend/docs/frontend-integration.md) before beginning the API migration.

### Private enquiry draft API

The default search demo still uses browser storage. The optional account preview
uses the Spring Boot API and PostgreSQL so the same draft can be retrieved on
another device signed into that account.

Call `/api/v1/enquiry-draft` with a customer bearer token from
`/api/v1/auth/login`. Use an approved venue UUID from `GET /api/v1/venues`;
browser demo venue IDs are not backend venue IDs.

- `PUT` saves or replaces the account's one draft. Send
  `{"venueId":"<approved venue UUID>","eventDate":"<YYYY-MM-DD>","guestCount":75,"agreedToSave":true}`.
  An identical retry returns the same reference. An invalid request returns 400;
  an unavailable venue or one below the party's general capacity returns 422.
- `GET` returns only the caller's draft, or 404 if none is saved.
- `DELETE` removes only the caller's draft and returns 204 even if it was absent.

The reference is not an access credential. Saving does not notify a venue, hold
a date, collect contact details, or create a booking. Known sourced layout or catering mismatches also return 422. Unrecorded facts
and availability are never confirmed by this API.

### Opt-in account draft preview

The normal demo is browser-only and remains unchanged when
`VITE_ENQUIRY_API_ORIGIN` is blank. To try account drafts, start the backend and
set `VITE_ENQUIRY_API_ORIGIN=http://localhost:8080` in the frontend environment
before running Vite. For non-loopback hosts use HTTPS. Set the backend's
`CORS_ALLOWED_ORIGINS` to the frontend origin, then open the planner's **Private
account enquiry** panel and sign in with an existing customer account (create
one through `POST /api/v1/auth/register` if needed).

Choose a venue from the backend catalogue, enter the date, guest count, layout
and catering requirement, and explicitly agree to save to the account. Local
demo drafts are not imported or deleted. The token stays in memory only, so a
reload or another device requires signing in again to reopen the same draft.

The API also accepts `layout` (`UNSPECIFIED`, `STANDING`, or `BANQUET`) and
`outsideCateringRequired` (boolean). Existing drafts default to unspecified
layout and no stated outside-catering requirement. These are planner
requirements, not venue facts. The account UI displays sourced facts where present and labels missing
layout, catering, and availability details as unconfirmed. No venue is contacted.

### Source-backed venue facts

The account preview displays published limits and outside-catering policies,
with source URLs and a review date, where available. The API
(`GET /api/v1/venues/{id}/fit-facts`) exposes those facts only for approved
venues. Known capacity and catering conflicts block saves on the server.
Unknowns do not block saving a private draft; they are never shown as a fit.
The preview also loads current facts when reopening existing drafts.
Availability is never inferred from catalogue facts.

The Austin library review remains held until independently verified; earlier Hyderabad research is out of market and not an import source.
Held/conflicting evidence must stay out of operational records. An authorized
admin uses the [review operator guide](backend/docs/review-operator.md) to inspect
an exact approved room and independently verified owner, attest source facts and
submit a revision-checked update. Stale/future facts are treated as unknown by
search and enquiry eligibility, not as reasons to exclude or confirm a room.
No listing, price, reservation, or notification is created by this workflow.

### Sourced catalogue search

In the opted-in account preview, describe an event (up to 600 characters) and review the fields filled automatically as you type, or enter them manually. Extraction is deterministic and local: the free text never leaves the browser, no model is required and no search is sent automatically. Search actual approved US backend records by state (or city and state), guest count (1–10,000), layout, outside catering, optional event type, indoor/outdoor setting and all selected amenities before signing in. Ambiguous or unsupported details must be reviewed. An optional explicit maximum total in USD excludes only listings with a current, independently reviewed unconditional minimum spend above the budget. A lower minimum or unknown minimum never confirms affordability. Legacy demo booking estimates and INR floor records are not used. Listing fields are distinguished from sourced fit facts. The backend
returns up to five approved venues, excludes known mismatches, and ranks
candidates with unresolved or conditional requirements after sourced matches. Availability is
never assumed. Selecting a candidate can prefill a new account form after
sign-in, but never saves automatically or replaces an existing draft.

`GET /api/v1/venues/shortlist?city=Austin&state=TX&guestCount=30&layout=BANQUET&outsideCateringRequired=true`
is read-only and returns public catalogue information. Optional parameters are `event=Corporate%20Event`, `space=indoor`, and repeated `amenities=Parking&amenities=Wi-Fi` (canonical listing labels). Only the reviewed structured filters are sent. Optional `budgetUsdCents=50000` ($500.00, exact integer cents, 1–1,000,000,000) is echoed as `budgetLimitUsdCents`; a fresh reviewed lower bound appears as `budgetFloor` with explicit currency USD, source and review date. The API echoes applied event, setting and amenity matches; the client refuses to label results from an older backend as matching filters it ignored. There is no automatic saving, actual availability, confirmed price, external AI cost, or automatic switch to demo results if the API fails. The default public demo stays sample-only.

A natural-language brief uses the expanded candidate endpoint with the same hard constraints and at most 90 eligible rows (one extra row probes truncation). The browser ranks the whole returned pool, shows up to five matches, and explicitly warns if more rows exist. Optional local AI can score the entire pool using current precomputed vectors and at most 30 uncached venue embeddings; excess misses or worker failure use keyword relevance for the whole pool. This is bounded retrieval, not a guaranteed global top five. No raw brief or query embedding is transmitted.

### Hosted preview preparation

Use the [zero-cost hosted pilot guide](backend/docs/hosted-pilot.md) for the
restricted Java API profile, HTTPS database connection, storage requirements,
provider choices and remaining release gates. `VITE_PUBLIC_BASE=/` builds
the frontend for a root-hosted static site, while the default remains the
sample GitHub Pages subpath. No actual hosted deployment or billing changes
are performed by this configuration.

### Optional internal enquiry review (not venue delivery)

A signed-in customer can explicitly consent to queue the exact saved draft
for internal platform review. No email, messaging, reservation, payment,
or owner notification occurs. The private draft itself is still private.
`POST /api/v1/enquiry-review` accepts the saved draft reference and its exact
venue/date/count/layout/catering fields, a UUID `requestKey` for retries, and
`agreedToInternalReview: true`. The server rechecks current approved venue
fit and exact draft contents; 409 means reload/review the current state.
One active (pending or internally reviewed) request per customer and ten new requests per rolling 24 hours
are enforced, with account-scoped retry keys. Replays return the original
reference; a withdrawn key cannot recreate the request.

`GET /api/v1/enquiry-review` shows the customer's active snapshot and review status; only
that customer can withdraw it using `DELETE /api/v1/enquiry-review/{reference}`.
Withdrawal clears the event snapshot and retains the minimal retry tombstone.
Editing/deleting the private draft does not change the queued snapshot; the
customer withdraws it separately. `GET /api/v1/admin/enquiry-reviews?size=25&page=0`
lists only pending requests in a bounded admin-only queue, with
no customer name, email, phone or account ID.
The admin-only `POST /api/v1/admin/enquiry-reviews/{reference}/decision` accepts
`{"outcome":"CHECKED"}` or `{"outcome":"NEEDS_CONFIRMATION"}`. CHECKED requires an
approved venue, a non-past date, fresh source-backed layout capacity (reviewed
within 90 days), and unconditionally allowed catering when requested;
unknown, stale, conditional or conflicting facts require further confirmation.
This is a point-in-time internal disposition, never an availability guarantee.
The customer can refresh or withdraw either outcome; withdrawal erases details
and decision metadata. Identical decision retries are safe; different outcomes
cannot overwrite a final disposition. Owner access and actual
consent-based venue delivery are deliberately not enabled. Retention and
account deletion workflow, approved owner delivery, and real venue data
are still launch gates.

`backend/catalogue/hyderabad-held-fit-facts.json` records three preliminary
room-specific banquet capacities from official property sources, reviewed
2026-12-24. These are research-only candidates, **not approved listings**:
confirm exact room/venue identity, ownership authorization and current facts
before import. Reception is not assumed to mean standing; outside catering,
prices and availability remain unknown. No venue images or marketing text
are copied.

### Optional verified venue-owner review (private preview)

V11 separates owner verification and customer permission from the internal review.
A listing's approved status alone does **not** qualify its owner for enquiry access.
An administrator must independently verify the exact current owner association
(outside the application, using authorized evidence), then explicitly attest it
with `PUT /api/v1/admin/venues/{venueId}/enquiry-owner-verification`
and body `{"expectedOwnerProfileId":"<UUID>","independentlyVerified":true}`.
Deleting the verification revokes all associated grants; verifying again requires
new customer consent. No real venue owners have been verified or contacted by this change.

For a CHECKED review with current source-backed fit, the customer uses
`GET /api/v1/enquiry-review/{reference}/owner-sharing` to see the venue/business
name and verification ID, then explicitly opts in by PUT on that path with
`{"verificationId":"<UUID>","agreedToOwnerReview":true}`. DELETE revokes access,
and withdrawing the internal review also removes the share. Stale facts,
changed owner association, unapproved listing, or past event suppress access.
The authenticated owner-only bounded `GET /api/v1/owner/enquiry-reviews` returns
only review reference, venue ID, event date, guest count, layout and outside
catering requirement. No account identifier, contact, private draft, notification,
price quote or booking is exposed. Revocation prevents subsequent API reads;
it cannot erase information already read. Owner/admin endpoints are API-only
at this stage; consent and revocation are available in the opt-in customer UI.

### Customer privacy lifecycle

The hosted `pilot` profile disables all legacy reservation/booking APIs,
including public availability and owner/admin booking routes. These prototype
routes remain available in non-pilot development environments for regression
testing. Search, private enquiries and consented owner review are separate.
Customer account closure uses authenticated `POST /api/v1/auth/me/delete` with
`{"password":"<current password>","confirmPermanentDeletion":true}`. It erases
the caller's account, drafts, review snapshots, tombstones and owner grants
in one database transaction. Existing legacy booking/audit references block
closure with a conflict rather than silently deleting reservation records.
Owners and admins cannot use this customer endpoint. Unexpired JWTs are
checked against the current account ID and role on each authenticated request.
An account that was deleted cannot be reused by an old JWT.

V12 tracks saved-draft inactivity. The pilot runs bounded cleanup every hour,
starting one hour after startup: drafts idle for over 90 days or events over
30 days past; active reviews created over 90 days ago or events over 30 days
past; withdrawn retry tombstones older than 7 days. Each sweep deletes up to
500 drafts and 500 reviews, skipping locked rows; owner grants cascade.
These are pilot retention defaults, not a promise of legal compliance.
Operator review of retention, backlog monitoring, backups and restoration
procedures is required before real data is onboarded. Backups retain old
contents until separately expired; data already viewed by recipients cannot
be recalled. No customer accounts are automatically removed by housekeeping.

### US market boundary (V19)

New owner listing requests explicitly declare `country:"US"` with a valid USPS state or DC code. Approval is still required. V19 leaves every existing listing without a country unclassified (including any prior Indian examples), and leaves V18 INR evidence in its original table; no values are relabelled, converted, or copied. A fresh independently reviewed USD lower bound belongs in the separate `venue_usd_budget_floors` table. Market changes invalidate existing recipient and fit evidence. The customer UI uses an explicit state, optional city (state-wide search if omitted), approved US records only, exact USD cents, and no legacy estimate. The US list/detail client uses `country=US`. Legacy city-only shortlist calls without a state are retained only for unclassified older development clients; they cannot apply USD budgets, and the old INR parameter is rejected. The new customer UI does not use that path.

The exact Florida/investor/15-member query is a regression test. Local deterministic interpretation now identifies common business-meeting and guest synonyms, state-wide intent and Pool; unsupported food, DJ and games remain visible for confirmation. It is **not** generative or comprehensive intent AI. The optional MiniLM semantic model still reranks eligible rows, not hard filters. User feedback, learned intent extraction, polished integrated role dashboards and truly verified US inventory remain follow-ups. No US venue availability or price is inferred from these synthetic tests.

### Customer journey increment

The restricted US pilot includes approved catalogue browsing (12 listings per
page), current venue detail and source-backed capacity/catering evidence,
shortlist-to-detail navigation and explicit preparation of a private enquiry.
Only same-origin approved image paths are rendered; external URLs, legacy
hourly/day rates, old discounts and legacy verification flags are not displayed.
A signed-in customer can review a different venue without changing their saved
draft until they explicitly save. Exact ISO or US numeric dates with a full
year can prefill the draft for review when unambiguous; search does not establish
availability. Relative dates, duration, food, decor, discounts and other
unverified needs remain visible as confirmation labels, not inferred venue facts
or stored/sharable requirements. Full owner/admin journeys and a consolidated
private UAT are not yet complete.

### Private venue owner workspace

An isolated `VITE_OWNER_MODE=1` build connects invited owners to their actual
US listing submission/editor, moderation status, image upload and separately
consented event requests. It uses the server's OWNER permissions and scoped
records, not the sample role picker. See [private owner integration](backend/docs/frontend-integration.md#private-owner-workspace-isolated-build).
The owner workspace does not expose customer identities, payments, booking
or outbound messages and is not deployed publicly. Full admin workflow and
integrated three-role UAT remain separate release gates.

The private administrator workspace now includes a pending-review queue,
exact-snapshot moderation, guarded recipient verification/revocation, reviewed
source evidence and internal enquiry dispositions in the existing isolated
operator build. See [administrator integration](backend/docs/frontend-integration.md#private-administrator-workflow).
This is distinct from a verified live three-role deployment.

See [connected synthetic browser UAT and search diagnostics](research/intent-evaluation/INTEGRATED-UAT.md)
for the verified three-role workflow and its remaining candidate-coverage,
unsupported-needs and deployment limitations.

### Private confirmation labels (V20)

Search can suggest eight canonical, unverified categories such as refreshments,
music, dates, and décor. The customer may deselect each before explicitly saving
a private draft. No raw search text or custom label is accepted. The exact
canonical set is saved in PostgreSQL and copied into a separate internal review
only with explicit consent; changed labels require reviewing the current saved
draft before queueing. Duplicate/unknown labels are rejected. Reviewers see
these categories but cannot mark a review CHECKED while any remain unresolved.
No owner sees these labels; owner sharing remains available only for a CHECKED
review, with separate recipient verification and customer consent. Withdrawal
clears the label snapshot; drafts, reviews and labels follow existing retention
and account deletion. No price, availability, booking or notification is implied.
