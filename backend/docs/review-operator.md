# Restricted pilot review operator guide

There is no admin/owner role picker in the hosted customer UI. This guide is
for authorized operators using a private HTTPS API client. No live venue
notification, contact details or reservation is produced by this workflow.
Treat all example UUIDs as placeholders, never run these on real records by
copy/pasting unexamined commands. Do not save or share credentials, tokens,
request bodies or private event data in logs, screenshots, Git or public tools.

## 1. Verify listing and owner independently

- Use the actual owner account to create a listing via `POST /api/v1/owner/venues`
  with the approved data and only authorized images. Review using `GET
  /api/v1/admin/venues?status=PENDING&page=0&size=20`; approve with `POST
  /api/v1/admin/venues/{venueId}/approve` only after checking listing identity.
  Otherwise use `POST .../{venueId}/reject` with a reason.
- Inspect `GET /api/v1/venues/{venueId}/fit-facts`; verify the exact room,
  layout, date, provenance and outside-catering conditions. Research-only
  held catalogue records are not approved listings. Do not invent prices,
  capacities or availability, or import held evidence into operational records.
- Use independently authorized identity/association evidence before attesting
  exact owner profile ID. As admin `PUT
  /api/v1/admin/venues/{venueId}/enquiry-owner-verification` with
  `{"expectedOwnerProfileId":"<verified UUID>","independentlyVerified":true}`.
  `DELETE` on this same path revokes shared access. A new verification requires
  new customer consent. Listing approval alone is not owner verification.

### Publish reviewed facts only against an independently matched room

This replaces the old manual SQL importer. The JSON research files are evidence
notes, not deployable catalogue records. Do not use them as bulk imports.

- Sign in as admin, complete the independent owner association verification
  above, and inspect `GET /api/v1/admin/venues/{venueId}/fit-facts`. This returns
  the exact approved listing (room name, address, city/state, maximum capacity,
  current owner profile and verified recipient, listing timestamp), the current
  facts and their revision (null if absent). Nothing is changed.
- Check the original official source again, exact room and layout (not reception
  inferred as standing), scope of catering conditions, and review date.
  Confirm the authorized association separately. Unknown facts stay null.
- Use `PUT` on the same endpoint, copy the exact `listing` object into
  `expectedListing`, copy `revision` into `expectedRevision`, and provide
  `"independentlyReviewed":true,"withdraw":false,"facts":{...}` with nullable
  `banquetCapacity,standingCapacity,capacitySourceUrl,outsideCateringPolicy,
  cateringSourceUrl,cateringConditions,reviewedOn` fields. Each known fact needs
  a credential-free HTTPS source and review date within 90 days. Capacity may
  not exceed the reviewed general maximum. No outbound model or network call
  takes place. The service locks the current listing and verified association.
- If a source is contradicted or must be withdrawn, use the same inspected
  mapping/revision with `"independentlyReviewed":true,"withdraw":true,"facts":null`.
  A stale listing or revision returns 409; inspect again rather than blindly retry.
  Changing/withdrawing facts revokes existing owner shares (new customer consent
  is required for future access); previous CHECKED statuses are historical.
  A change to room identity/address/location/owner/capacity invalidates attached
  evidence and its verified recipient, even if the listing is approved again.
- Public reads, shortlist and draft/review admission ignore expired or future
  evidence. Unknown facts still require confirmation. Internal CHECKED and owner
  access require fresh evidence as before. Neither a published source nor an
  operator attestation confirms inventory, availability, price or reservation.

### Optional independently reviewed USD minimum spend (V19)

Do not copy legacy hourly/day prices, ambiguous “starts at” marketing, minimum
guest packages, date-specific rates, deposit amounts, or conditional offers.
Record only a source-backed USD lower bound, in exact integer cents that applies to **every**
event for this exact listing (including discounted/off-peak bookings). If the
source is conditional, expired, contradictory, private or unavailable, leave
the floor unknown. This is not a quote, currency conversion, total-cost
estimate or promise of availability. Do not use fractional cents or publish zero. Only approved explicitly US-classified listings are eligible; old V18 INR rows are isolated and never converted.

- After independently verifying the exact owner/room association, inspect
  `GET /api/v1/admin/venues/{venueId}/budget-floor`. Copy its `listing` and
  `revision` into `expectedListing` and `expectedRevision` for a `PUT` to
  the same path. Include `"independentlyReviewed":true,"withdraw":false`,
  and `"floor":{"minimumTotalUsdCents":50000,"currency":"USD","sourceUrl":"https://example.test/guide","reviewedOn":"YYYY-MM-DD"}`
  (synthetic example only). The public HTTPS source must have no credentials,
  query parameters, private URLs or access tokens. Review must be within 90 days.
  If the listing timestamp, verification or revision changes, reload before
  attempting anything; do not auto-retry a stale review.
- Withdraw using the current snapshot, `"withdraw":true,"floor":null`.
  Owner verification revocation, listing changes or withdrawal invalidate the
  stored floor; expired or future facts are not used. Admin inspection/update
  is private. Public shortlist only returns the bound, public source, date
  and requested limit, never admin/owner identifiers.
- A budget search excludes solely a currently reviewed floor strictly above
  the maximum. Unknown, stale, and lower/equal minimums remain candidates.
  No budget status changes capacity/policy or internal review/owner sharing.
  Before exposing restored data after disaster recovery, clear all restored
  price floors and independently review current evidence again.

## 2. Process the private internal review queue

1. Sign in as an authorized admin with `POST /api/v1/auth/login`; use its
   short-lived bearer token privately in the Authorization header. Retrieve
   `GET /api/v1/admin/enquiry-reviews?page=0&size=25`. Each page contains at
   most 50 rows. Do not copy the review snapshot out of the system.
2. For each reference, check the approved listing and current published
   layout-specific evidence; a conditional catering policy is not an
   unconditional match. A stale source, unclear requirement or unverified
   availability is not proof. Record `POST
   /api/v1/admin/enquiry-reviews/{reference}/decision` with
   `{"outcome":"CHECKED"}` only when the published facts support the
   requested layout and catering criteria; otherwise use
   `{"outcome":"NEEDS_CONFIRMATION"}`. Backend rejects invalid CHECKED
   decisions. Neither disposition asserts availability or venue approval.
3. A repeat of the same decision is idempotent; a changed decision conflicts.
   Withdrawn/deleted reviews should not be processed. The customer can refresh
   in the hosted UI; do not send a separate notification without permission.

## 3. Verified-owner viewing

After CHECKED, the customer must explicitly opt in to the exact independently
verified recipient via the customer UI; never grant on their behalf. An
approved owner uses their own token with `GET
/api/v1/owner/enquiry-reviews?page=0&size=25`. Returned fields are reference,
venue ID, date, guest count, layout and outside-catering requirement only.
Customer identifiers, contact data and draft references are not returned.
Rights are checked on every fetch. Withdrawal, deletion or verification
revocation remove future access, but cannot erase data already viewed.

## 4. Safety gates before external access

Use an invite-only restricted environment with HTTPS, edge limits, reviewed
privacy/retention and controlled operator access. The implemented registration
has no automatic email verification or self-service password reset. Verify backup expiry and restoration
and retention backlog monitoring (service must be running). The public sample
site and production data must never be mixed. No bookings or payment endpoints
are available in the pilot Spring profile. Real owner onboarding, independently
checked facts and operational access still require authorization; this runbook
is not a public launch approval.

## Restricted pilot onboarding (no automatic email)

The `pilot` profile requires a single-use, 256-bit invitation code for both
CUSTOMER and OWNER registration. ADMIN never self-registers. No code is issued
by the public API. Bind each invite to the exact normalized email and role;
verify the recipient independently before giving them the code in an approved
private channel. This is not automated email verification. Owner invitations do
not confer venue verification or approval. No actual invitation is sent by this
application.

An authorized database operator can generate a code on a trusted local machine:
`openssl rand -hex 32`. Keep the code private and compute the SHA-256 digest of
the exact 64 lower-case hexadecimal characters (no trailing newline): use a
secure local prompt, not a command-line argument or shell history. Store **only**
the digest. In a verified TLS psql session:

```sql
\prompt 'SHA-256 digest: ' digest
\prompt 'Verified recipient email: ' email
\prompt 'CUSTOMER or OWNER: ' role
INSERT INTO pilot_registration_invites (token_digest,email,role,expires_at)
VALUES (:'digest',lower(btrim(:'email')),:'role',now()+interval '24 hours');
```

Deliver the original code once to that recipient; never paste it into a URL,
repository, log, shared chat, or analytics. The frontend accepts it in a
password-style field and sends it only inside the HTTPS registration body.
Use the same email and role at signup. The database deletes the digest in the
account transaction, so concurrent replay cannot create another account and
rollback preserves an unused invite. To revoke, delete the row by digest.
Expired invitations are rejected immediately and purged by bounded hourly
housekeeping (monitor if the service sleeps).

Authentication POSTs are capped at 12 requests per transport peer and 60
globally per minute per process, with at most four in-flight authentication requests, before body parsing/BCrypt, in addition to the
existing login-failure throttle. A shared reverse proxy may appear as one
peer; forwarded client headers are deliberately not trusted. Counters reset
on process restarts. Keep a small invite-only cohort; configure an upstream
request-size and rate limit on the chosen host before wider access.

Never reset an account via an unverified email request. There is no self-service password reset. Use verified operator-assisted recovery below. Do not bypass account ownership or collect passwords on their behalf. This limitation blocks broad public release.

## Verified customer password recovery

Only a privileged database operator, after independently confirming the original
recipient's identity through an approved channel, may issue a reset code. Never
issue it merely because someone knows an email address. If verification fails,
do not reset. No recovery request email, public issuance endpoint, or owner/admin
self-service exists. Record the authorization and identity verification in the
restricted operator audit record without recording the raw code/password.
Generate a new 256-bit code and digest privately as for invitations. Issue a
single expiring code to the exact customer ID and credential generation; this
replaces any previous code. In a verified TLS psql session, review the exact
account mapping before committing:

```sql
\prompt 'Independently verified customer UUID: ' customer
\prompt 'SHA-256 digest: ' digest
BEGIN;
SELECT id,email,role,credential_version FROM users
WHERE id=:'customer'::uuid AND role='CUSTOMER' AND password_hash IS NOT NULL FOR UPDATE;
-- If the mapping is not exact, ROLLBACK instead of continuing.
INSERT INTO pilot_customer_recovery(customer_id,credential_version,token_digest,issued_at,expires_at)
SELECT id,credential_version,:'digest',now(),now()+interval '15 minutes'
FROM users WHERE id=:'customer'::uuid AND role='CUSTOMER' AND password_hash IS NOT NULL
ON CONFLICT(customer_id) DO UPDATE SET credential_version=excluded.credential_version,
token_digest=excluded.token_digest,issued_at=excluded.issued_at,expires_at=excluded.expires_at;
COMMIT;
```

Deliver the code privately only to the verified customer; they use the recovery
form or POST /api/v1/auth/recover with JSON code and newPassword over HTTPS.
No password/token in URL, logs, or operator record. One successful transaction
consumes the digest and rotates the password and credential generation. All
older JWTs fail subsequent authentication; requests already admitted may
complete. Existing private drafts/reviews remain. Revoke unused codes by
customer_id; expired codes are purged. If compromise is suspected, independently
verify identity and revoke the existing credential generation and owner shares
through the restricted incident process before issuing a code. Admin/owner
recovery is a separate offline, independently verified operator process.
V15 intentionally invalidates all JWTs issued before the migration.

## Private browser console (optional)

The separate admin-only catalogue console replaces manual JSON entry for
**approved venue fit facts and unconditional USD budget floors**. Build it
separately, never into the customer demo or public site:

```bash
VITE_OPERATOR_MODE=1 VITE_PUBLIC_BASE=/ \
  VITE_ENQUIRY_API_ORIGIN=https://private-operator.example.test npm run build
```

Serve only `dist-operator/` on an independently access-controlled private HTTPS
origin with the same-origin `/api/v1` reverse proxy to the pilot backend.
Use the exact host in the pilot CORS configuration and apply the emitted
`_headers` at the actual HTTP edge (CSP, no-store, no-referrer, noindex).
Static hosting alone is not an access-control boundary. Do not add this
artifact to GitHub Pages, the customer pilot or the active UAT. The console
refuses authentication if the configured origin differs from the browser
origin; customer and owner logins cannot open an operator session. The server
still enforces ADMIN permissions on every call. No credentials, tokens,
listing snapshots or input persist in browser storage. Use a dedicated trusted
admin browser session; sign out when finished.

1. Sign in with your authorized admin account. Load approved listings and select
   the exact room, or enter its UUID. Inspect capacity/catering or USD minimum.
2. Compare the displayed room/address, owner and verified recipient IDs,
   timestamp and revision against independently authorized evidence. Use the
   original public source separately; the console never fetches it. Publishing
   is disabled without an independently verified recipient. Listing moderation
   and owner verification remain the separate API procedures above.
3. Enter only supported facts; blanks remain unknown. Confirm independent
   review explicitly. Save sends the exact inspected listing and revision.
   Editing any field clears the confirmation. The API validates date, source,
   constraints and role. On a conflict or uncertain write, the console clears
   the snapshot and requires a fresh inspection; it never retries a mutation.
4. Withdraw requires an existing revision and a separate explicit confirmation.
   Fit-fact changes/withdrawal may revoke existing customer shares. Budget floor
   never asserts total price or availability. No enquiry decision, owner share,
   external message or owner verification happens through this console yet.

Test only with disposable synthetic data using
`OPERATOR_BROWSER_SMOKE=1` with the existing TLS PostgreSQL backup rehearsal
after building the operator for `https://127.0.0.1:18765`. The script tests
role denial, exact snapshot, stale write conflict, publish/withdraw and budget
boundary through the real API, plus mobile overflow, signout and no web storage
or offsite traffic. Operator UI is not public deployment approval.
