# Connected synthetic UAT, December 30, 2026

**Not deployed publicly.** One real packaged Spring Boot API, disposable TLS
PostgreSQL 17.12 with migrations V1–19, Chromium 390×844 and three distinct
loopback HTTPS origins. No real venue/customer data, no third-party inference,
no stored browser token, pricing quote, booking or notification.

## Browser journey

1. An invited owner signs in, creates a US Austin listing with 42-person
   capacity, corporate event and Wi-Fi. Pending listings are invisible to
   anonymous search.
2. Admin inspects and approves the exact pending snapshot, separately verifies
   the recipient, publishes synthetic source-backed banquet capacity 40 and
   unconditional outside catering, and reviews minimum total USD 2,000.
3. Customer search now sees the listing; the separate synthetic minimum
   USD 2,501 venue is excluded by a USD 2,500 cap even with preferred parking.
   Unknown total cost is explicitly not confirmed. A 1,000-person request
   returns an empty shortlist.
4. Customer opts into pinned local MiniLM, searches a product launch for
   fourteen guests with banquet/outside catering, budget and date. The
   reviewed venue ranks first above the unknown fit. Customer opens details,
   signs in, explicitly saves the date/count/layout/catering draft, then
   separately queues the internal review. The admin checks current source
   facts. No owner lead appears yet.
5. Customer refreshes the reviewed snapshot, checks the verified recipient,
   explicitly grants owner access. Owner UI displays the consented event
   details and no customer contact. Customer revokes access; owner reload
   shows no leads. In a fresh browser context, simulated model asset failure
   falls back to keyword ranking without reintroducing the over-budget venue.
6. All three pages fit the mobile viewport; no cross-origin requests, private
   raw query in request parameters, browser storage, or JS errors observed.

Actual input strings, interpreted API filters, returned pool and ordered
shortlist, measured wall time in a single local run are in
[integrated-results.json](integrated-results.json). This is an integration
diagnostic, not a service SLA or measured production accuracy.

## Parser diagnostics

- Original 54 labelled examples: 172 of 195 fields exact after bounded written
  headcounts, named month dates and scoped budget/negative-extra fixes (zero
  observed incorrect nonempty hard fields).
- New initial 20-example diagnostic: 82/86 exact, one wrong hard field
  (preferably parking), three omissions. Fixed preferably and Oregon's
  explicit OR abbreviation. Re-run 84/86 exact, zero observed wrong hard
  fields, two omissions (written hundreds and misspelled confernce). That
  re-run is regression evidence, **not** independent holdout evidence.
- Six further authored examples not used for those fixes: 32/32 exact labelled
  fields. Tiny synthetic samples do not establish broad real-world accuracy.

## Remaining gates

The original Dec 30 31-venue same-tier Boulder fixture demonstrated the earlier limit:
SQL returns 30 names before local relevance scoring. The deliberately most
relevant alphabetically 31st venue is missing, and only five of those 30 are
displayed. Candidate inclusion is separate from ranking quality. The UI
reports a truncated pool; this is **not** full-catalogue semantic retrieval.
The next increment expands that pool; see [coverage results](COVERAGE-UAT.md) for the new bounds and actual tests. Independently assess useful shortlist recall and ranking before launch. Unsupported needs such as decor, meal/DJ requests,
duration and discount are visible for confirmation; they are not currently
persisted or shared, as the interface states. Written hundreds, misspellings,
ambiguous dates/preferences and unsupported amenities still need review.
Real verified US inventory, production hosting/operations and the user's
single private browser test deployment remain unfinished.

To reproduce: build customer pilot (semantic assets pinned) for
`https://127.0.0.1:18765`, owner workspace for `https://127.0.0.1:18766`,
operator workspace for `https://127.0.0.1:18767`. Use the disposable rehearsal
prerequisites in the backend docs and run `INTEGRATED_BROWSER_SMOKE=1` with
`backend/ops/rehearse-backup.sh` (the updated coverage rehearsal also requires
`MODEL_DIR` and an offline precompute Python environment as documented in
[coverage results](COVERAGE-UAT.md)). It exits before the separate backup check
because it changes synthetic fixture counts. The harness uses a role-specific
edge allowlist; real hosting must enforce equivalent origin, TLS and
authorization boundaries.
