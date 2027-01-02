# VenueLookup | Private US pilot testing checklist

**Build under test:** `6456f4931afb0cd682f7061497c727bd06d0b05c` (Flyway V1–V20).
[Draft PR #3](https://github.com/vivekraj2205/VenueLookup/pull/3) · [GitHub CI](https://github.com/vivekraj2205/VenueLookup/actions/runs/52909059286)

This is a browser-only testing guide for the real search-first pilot, not the
public sample demo. The three integrated pages share one Java 21/Spring Boot
API and one PostgreSQL database. Hosting the updated build still requires an
authorized, verified private environment. Do not use the older demo link as
evidence of V20. The operator must supply the actual customer, owner and admin
HTTPS URLs, synthetic test sign-ins and fixture list **after** deployment.

Use a browser, not a local installation. Sign in through the private hosting
gateway first. No credit card, payment, real customer data, real venue contact,
or booking. All venue names, addresses, reviewed sources and accounts below
are synthetic fixtures; never present them as real inventory.

## 1. Customer: browse and understand search (5–10 minutes)

1. Open the customer page. Search and browse without signing in. Inspect the
   catalogue listing, details, image or neutral placeholder, general capacity,
   and independently reviewed layout/catering evidence. A pending or rejected
   listing must not appear.
2. Paste each brief in **Describe your event (optional)** and review the
   highlighted fields before pressing **Search catalogue**. Use
   **Reset filters from description** to start over. Manually correct fields
   if a brief is unclear. The backend never receives the raw description.
3. Compare exact results and reasons, not merely whether a card appeared.

| Brief (synthetic) | Expected interpreted fields / outcome |
| --- | --- |
| Product launch in Austin, TX for fourteen guests on 2027-02-14; banquet seating; outside catering; under $2,500.; modern decor; lunch; no DJ | Austin TX, 14, Corporate Event, banquet, outside catering, $2,500 maximum, explicit date hint; food/date/decor remain confirmation needs; no DJ need. A verified $2,501 floor must be excluded. |
| Lunch and dinner in Austin, TX for 14 members; event duration 14 minutes; discount | 14 guests; food, duration, discount labels; **not** a product launch, not a verified discount. |
| Event in Austin, TX for 14 days | Count blank; duration confirmation; enter headcount manually. |
| Event in Austin, TX for 14 minutes | Count blank; duration confirmation; enter headcount manually. |
| Board meeting in Austin, TX for 14 guests on 2027-02-14; under $2,500.; prefer parking. | Corporate Event and $2,500 max; parking is not hard-required. Date is a review hint, not availability. |
| Event in Austin, TX for 1000 guests | No matches in the synthetic fixture; don't invent a venue or bypass capacity. |
| Event in Austin, TX for 14 guests; on next Friday; maybe DJ; no discount needed | Date not guessed; DJ/date are review needs, no discount need. |
| Board meeting in Austin for 14 guests | Select the US state manually; no inferred state. |
| Event in Austin, TX for one hundred guests | Known omission: written hundreds not extracted. Enter 100 manually; no guessed partial count. |
| Event in Denver, CO for 20 guests; vintage jazz saxophone performance | Denver CO, 20; "vintage" may produce optional decor confirmation. Review/remove it if inappropriate. |

Use dates in the future relative to the test date. Mandatory filters and
verified lower-bound prices take precedence over similarity. Unknown minimum
cost does not equal free or confirmed within budget. A specific event date is
never proof of availability. No INR or non-US inventory.

## 2. AI, explanation and scaling (5 minutes)

- Enable **Optional local AI ranking and event suggestions**. The first use
  downloads approximately 39 MB of pinned, self-hosted MiniLM assets. The
  query remains on the device; no paid API or external inference.
- In an ambiguous event brief, try **Suggest event type with AI**. It may
  abstain. Only pressing the explicit matching **Use ...** control changes a
  filter. Dismiss a wrong suggestion and choose the correct event.
- With the 90-row Boulder synthetic fixture, try
  "Event in Boulder, CO for 20 guests; astrophotography rooftop telescopes"
  and "Event in Boulder, CO for 20 guests; stargazing from a rooftop".
  The precomputed data should include the alphabetically 90th telescope
  venue. Compare keyword and local AI ranking. The measured December 31
  integrated rehearsal ranked that target first for both diagnostic queries.
- With the 91-row uncached Denver fixture, try the Denver brief above.
  The system must disclose that additional eligible venues exist: 90 rows
  are scored, five are displayed. With more than 30 uncached candidates,
  the entire candidate pool uses keyword fallback instead of mixing scores.
- Disable AI and repeat; search must remain useful. In a developer test,
  block a model asset request and verify an honest fallback and the same
  hard constraints. The model is not a general-purpose chatbot or a
  guarantee of perfect English extraction.

Record the actual filters, returned count, top results, reasons, any skipped
needs and latency. Do not score unknown availability/discounts as correct
matches. A synthetic test does not establish real-world accuracy.

## 3. Owner + administrator: publish a listing (5–10 minutes)

1. Open the **private owner workspace** in a different tab/origin. Sign in
   with the synthetic owner, click **Add US venue**. Example name
   "Synthetic Connected Business Hall", space type Meeting room, address
   "42 Test Ave" (fictional), Austin TX, 42 guests, indoor,
   owner-claimed USD rate 125.50/hour, Corporate Event, Wi-Fi, description
   "Board meeting and product launch space for business presentations.
   Banquet layout." Confirm only these fictional test facts and **Submit for
   review**. Assert PENDING and not visible on customer search.
2. Upload a small synthetic PNG/JPEG/WebP you have permission to use and
   supply alternate text. The owner and admin should see it; the customer may
   see it only once the listing is approved. Check invalid type/size.
3. Open the **private catalogue operator** tab/origin. Sign in as synthetic
   admin. **Load pending listings**, inspect the exact listing, reject with a
   reason or approve after attesting to the exact snapshot. Owner sees
   rejection, can edit and resubmit; approval changes public visibility.
4. **Load approved listings**, select the listing, **Inspect exact listing**,
   attest to the exact recipient and **Verify exact owner recipient**.
   Publish a synthetic banquet capacity of 40, outside catering ALLOWED,
   source date today; use clearly fictional source URLs
   `https://example.test/connected-capacity` and
   `https://example.test/connected-catering`. For the budget evidence category,
   inspect again and publish the unconditional minimum USD 2,000 with
   `https://example.test/connected-budget`. These are operator test inputs,
   not real evidence. Assert verified fit and compare $2,000 vs $2,501.
5. If owner edits the same listing after admin inspection, the old snapshot
   must be refused; load the revised version and review anew. Owner edits
   invalidate previous approval/evidence where applicable.

## 4. Customer: private draft, internal review and owner handoff (10 minutes)

1. On customer site, search with the product launch brief above (replace
   the date if needed). Open a compatible approved listing via **View ...**
   and press **Prepare private enquiry**. Sign in with the synthetic
   customer, or register using the separately issued test invitation. The
   selected venue, date, guests, layout and catering should carry forward.
2. In **Keep confirmation needs in this private draft**, uncheck decor;
   retain food/date. Verify saving is impossible without explicit consent.
   Check **Save this private draft to my account**, then **Save to account**.
   Sign out and back in; verify the exact saved fields/labels. Edit/cancel
   should not change the saved draft.
3. Consent separately to the internal review and **Queue internal review**.
   Admin **Load pending enquiries**, inspect this exact event and see the two
   retained labels; **CHECKED** must be disabled. Record **NEEDS_CONFIRMATION**.
   Customer **Refresh review status** sees more details need confirmation;
   no owner access is offered.
4. Withdraw the review and confirm erasure of the review details. Edit the
   private draft; if the fictional test no longer needs food/date confirmations,
   uncheck those labels, save, and queue anew. Do not remove actual
   requirements just to pass a review. Operator checks current independently
   reviewed fact evidence and makes a CHECKED decision. This means published
   fit has been checked, **not** availability or booking confirmation.
5. Owner **Load shared enquiries** should be empty until the customer
   separately selects **Check verified recipient**, reviews limited event
   fields, consents and presses **Allow owner review**. Owner reloads and
   sees only limited event details; customer email, phone, raw description
   and confirmation labels must never appear.
6. Customer **Revoke owner access**; owner reloads and loses access. Test
   withdrawal and draft deletion, and verify account isolation with a
   second synthetic customer. Delete only a disposable test account using
   the explicit password and confirmation flow. An old login should fail.
7. Test owner/admin/customer sign-in using the wrong role, refresh after sign
   out, mobile viewport and keyboard navigation. No cross-role private data,
   offsite browser model calls, persisted browser tokens or booking/checkout.

## What was actually verified before hosting

The V20 local rehearsal exercised the three role-specific HTTPS origins
against the exact Maven jar SHA-256
`d3a6f5a24fae143b507ce94321307402c512c7b1dc1ad6e9711c8848c829f4f5`,
PostgreSQL 17.12 with verify-full TLS and migrations V1–V20,
real Chromium 390×844, synthetic fixtures. It passed the scoped search,
90-candidate AI and fallback, source-backed USD exclusion, owner listing,
moderation, private draft, new retained-label removal and review workflow,
separate owner consent and revocation. Negative API checks rejected raw,
duplicate, null-element or oversized labels (400), stale snapshot (409),
and missing consent (400); reordered retry returned the same snapshot,
draft edits did not mutate review, withdrawal cleared labels.
53 frontend tests, lint, three role builds, 60 Java tests, nine Python ops
tests, npm runtime audit zero and OSV 153 exact runtime dependency coordinates
zero. The 34 Docker-dependent integration tests were skipped in the local
environment and exercised by GitHub CI, which also passed the TLS edge
rehearsal. Earlier [coverage diagnostics](COVERAGE-UAT.md) show exact
candidate counts/latencies. This does not guarantee a bug-free,
production-ready, publicly available product.

## Hosting gate (operator, not a user installation step)

Use a private 2-core GitHub Codespace for a short-lived, synthetic-only
rehearsal within the included quota, with paid spending blocked at $0.
Forward only the three verified private HTTPS role ports; give one guide
entry link to the tester. Serve built role-specific apps with the
existing precise CSP, role-route allowlists, cookies stripped before
the backend, Java and TLS Postgres loopback-only, randomized synthetic
credentials and no-store test guide (no secrets committed).
The GitHub edge needs authenticated same-origin requests; any private test
adaptation must stay on a dedicated test branch, never in the product build.
Confirm GitHub port visibility, unauthorized access, correct release SHA,
all three links, seeded US test data, model retrieval, negative checks,
memory and health on the real host before sending a link. Keep the old test
dataset unchanged unless the owner explicitly authorizes replacement.
Stop Codespaces after testing; not a permanent production host, nor a
production SLA. Current account usage and private budget are not proof that
a new deployment has run. Do not change billing, port visibility to public,
or real data/production settings. No new paid hosting.
