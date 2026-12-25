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
has no email verification or password reset. Verify backup expiry and restoration
and retention backlog monitoring (service must be running). The public sample
site and production data must never be mixed. No bookings or payment endpoints
are available in the pilot Spring profile. Real owner onboarding, independently
checked facts and operational access still require authorization; this runbook
is not a public launch approval.
