# Search-first release candidate: engineering handoff

## Architecture

React/TypeScript/Vite static frontend → HTTPS REST API (Spring Boot 4.2,
Java 21) → PostgreSQL 17 (Flyway) and private durable local image storage.
One modular monolith and one API process; separate sample demo build.
The natural-language parser maps supported event terms to explicit filters,
including location, guest count, layout, outside catering and amenities.
PostgreSQL supplies verified capacity/policy facts; ranked results explain
the criteria and unknowns. No paid model, hallucinated prices, automated
booking, refund, payment, reservation or notification. Optional pinned
MiniLM event suggestions and semantic ranking run in the browser, after
reviewed hard filters, on up to 90 eligible database candidates. Event planning
beyond venue shortlisting remains out of scope.

The customer invitation and recovery flow is operator-mediated. Customers
save private drafts, request internal review and separately consent to
sharing limited event fields with the independently verified venue owner.
Owners and administrators use separate private browser workspaces. Customers
can retain eight allowlisted unverified confirmation labels in a draft and internal
review; those labels block CHECKED and never reach owners. No owner
or customer contact data is disclosed by that flow, and no enquiry is sent
automatically. Withdrawals, deletion, expired evidence and revoked recipient
verification constrain subsequent access; prior reads cannot be recalled.

## Zero-cost infrastructure decision (checked 26 Dec 2026; rechecked 31 Dec)

| Component | Proposed host and limitations |
| --- | --- |
| Static frontend | [Cloudflare Pages](https://developers.cloudflare.com/pages/platform/limits/) free static assets, provider subdomain, HTTPS; do not add paid Workers or custom domain purchases. |
| Java API + durable images | [OCI Always Free](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm) A1 VM, if the region has free capacity. Use only eligible shape and persistent block volume within allowances. Idle instances may be reclaimed. [Identity verification requires eligible card details](https://www.oracle.com/in/cloud/free/faq/). No paid conversion. |
| PostgreSQL | [Neon Free](https://neon.com/docs/introduction/plans) candidate: 1 GB/project, 100 CU-hours/month/project, 5 GB transfer; scaling to zero and quota suspension are acceptable only for restricted pilot. PostgreSQL 17 supported; verify migrations (including btree_gist) with a direct TLS connection and least privilege. Scheduled backups are not on Free. Alternatively use PostgreSQL on the authorized OCI VM with separate backup. |
| Search/inference | Built-in parser, PostgreSQL filtering, optional on-device MiniLM and cached embeddings; no model-provider or vector service bill. |
| Backup | Operator-maintained encrypted separate storage with hard zero-cost limits; do not keep the sole backup on the same volume. Off-host capacity and deletion ledger are still unverified. |

Render [Free](https://render.com/docs/free) has 512 MB RAM, sleeping compute
and a nonpersistent filesystem. Without an attached payment method,
outbound quota exhaustion suspends service; with one, overages may be
charged. Free database expires. This is only a possible text-only
development preview after explicitly disabling uploaded storage, **not** a
production host or compatible durable-image deployment today. GitHub Pages
is a sample demonstration only ([terms](https://docs.github.com/en/site-policy/github-terms/github-terms-for-additional-products-and-features)).
Do not substitute trials or paid upgrades for a sustainable zero-cost host.

### Further hosting checks (January 2, 2027)

- [Northflank billing documentation](https://northflank.com/docs/v1/application/billing/pricing-on-northflank)
  and [pricing](https://northflank.com/pricing): Sandbox includes limited
  always-on resources but requires a payment method and is intended for
  testing, not production. No card-free durable production fit is proven.
- [Hugging Face Spaces overview](https://huggingface.co/docs/hub/spaces-overview):
  new Docker compute Spaces require a paid account plan even on CPU Basic;
  the default disk is not durable. Static Spaces do not run the Java API.
- [Cloudflare Containers](https://developers.cloudflare.com/containers/) need
  Workers Paid; Pages remains a static hosting candidate only.

Do not register or enable billing for these alternatives. Keep the existing
private UAT for testing while validating a separate approved production host.
A billing alert alone is not a zero-spend enforcement mechanism.

## Release gate checklist

| Gate | Status |
| --- | --- |
| Search, evidence, consent, authentication, role boundaries | Implemented; tested with synthetic PostgreSQL records and browser/API checks in the development environment. |
| Image visibility, input and request limits | Application controls and standalone direct TLS proxy template implemented; passed synthetic local packaged-app rehearsal with patched nginx 1.30.9; chosen-provider network, quotas, load and memory remain unverified. |
| Data deletion and encrypted backup | Implemented; synthetic restore rehearsal. Establish independent erasure/revocation ledger, durable backup location, retention and operational procedures. |
| Real infrastructure | Not provisioned. Need owner-approved account/host access, HTTPS routing, secret injection, private DB, persistent volume and actual provider compatibility/price checks. |
| Real venue supply | Held research candidates are not approved inventory. Need independently mapped, current source facts and operator/owner consent; no invented results or scraped copyrighted images. |
| Real enquiry delivery/operations | Internal review and consent sharing implemented; actual notification, response-tracking policy and authorized operating team need real-world validation. |
| Public launch | Not authorized or production verified. Keep draft PR and sample demo separate. |

### First deployment rehearsal (after owner approval)

1. Confirm an eligible no-charge compute account/region and block volume;
   no card/payment changes or upgrade without explicit approval. Use three
   restricted test origins; create a new disposable PostgreSQL database.
2. Build from the exact tested commit, verify CI, start as a non-root service
   with loopback-only Java, no dev profile or sample seeding. Configure HTTPS
   reverse proxy and exact CORS; validate server certificate, actual forwarded
   header handling, request body/header limits, timeouts and rate limits.
3. Check Flyway V1–V20, real provider btree_gist, health and restricted docs;
   real-browser search, auth, consent/recovery/deletion, current image
   visibility, quota and burst/concurrency response. Measure cold start,
   memory/CPU under load and storage persistence after restart. Verify app
   cannot open traffic before successful health checks.
4. Exercise encrypted backup and restore on a fresh isolated database and
   volume. Verify erasure replay, rotate credentials, redact logs and run
   release acceptance with synthetic records only. Record provider usage and
   stop on any risk of billing or durability loss.
5. Onboard real venues only with verified mapping and permission, test actual
   lead workflow with consenting participants, then decide whether to merge
   and launch. The final go/no-go is based on evidence, not a fixed date or
   percentage estimate.

If OCI capacity or card verification is unavailable, ask for a different
approved persistent host or permission to pursue a deliberately reduced
text-only preview. Never label a free test service a production launch.

For a short-lived private browser test rather than permanent hosting, use the
[private US UAT checklist](../../research/intent-evaluation/PRIVATE-UAT-CHECKLIST.md).
GitHub Codespaces can provide included personal compute/storage under its
[$0 budget rules](https://docs.github.com/en/billing/concepts/product-billing/github-codespaces),
but must be private, capped, and stopped when idle; it is not a production host.
The separate private US V20 synthetic environment was verified December 31
on test-only revision `87efbe1`; customer, owner and operator workflows ran
against the actual backend. On January 2, reopening the existing Codespace
restored its three private forwarded health routes and guide. Use the
[private resume runbook](private-uat-resume.md). No paid usage or public
launch; updating the hosted test revision requires separate approval.

For the initial supply cohort and concrete policy/eligibility cases, see
[held Austin supply research](../../research/intent-evaluation/AUSTIN-SUPPLY-HELD.md).
No real room has been onboarded or independently owner-verified by that note.

### Legacy concurrency regression (December 31)

A documentation-only CI rerun exposed an intermittent PostgreSQL exclusion
index deadlock (SQLSTATE 40P01) in the legacy booking acceptance test. The
search-only pilot continues to disable all booking endpoints. A per-venue
transactional row lock now serializes legacy decisions before mutable booking
state is loaded; the exclusion constraint remains the final protection.
The exact locally packaged jar
`808b467bca021466365fb9bdb46f17b0410b18c93f74dbdf57d976f9ce9fae0e`
passed 60 Java unit/architecture tests, all V1–V20 migrations on disposable
PostgreSQL 17.12 verify-full TLS, and 12 actual concurrent overlapping accept
pairs through the local HTTP API: each pair returned exactly one 200 and one
409 slot_unavailable, and no deadlock was logged. Each losing pending request
was cancelled. The CI regression test now repeats five times. Fresh OSV scan
of 153 exact packaged runtime dependency coordinates found zero matches.
This repairs a legacy regression; it does not enable booking, payments or
public launch.
