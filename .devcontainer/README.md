# Private US V20 browser UAT only

This is a dedicated synthetic testing branch, not the product or public demo.
Use the existing approved 2-core Codespace only, paid budget $0. No billing
changes, no new Codespace, no public port. Forward 8081 customer/guide, 8082
owner, 8083 operator, all **Private**. Confirm the actual GitHub port visibility
before sharing any URL. The guide is customer port /uat/ and includes links,
random synthetic passwords and steps for every role. Java API and TLS Postgres
bind loopback only, on 18081 and 15442. The role routes are isolated and edge
cookies are stripped; test-branch same-origin fetch credentials only support
GitHub authentication. No real data or outreach. Local model assets and
optional precomputed caches are pinned; if the Python toolchain cannot prepare
the cache, the guide reports fallback rather than claiming AI coverage.

Keep existing ~/.venuelookup-uat untouched: V20 uses separate
~/.venuelookup-uat-us-v20 state. Stop old synthetic processes to save resources
only after checking ownership/paths; no deletion or destructive migration.
The start script uses exact HEAD, builds three roles and generates guide with
actual branch revision; it does not publish or alter forwarded-port privacy.
Verify actual HTTPS, all three pages, role paths, credentials, V20 migration,
fixture counts and no external calls after start. On setup failure review
private logs; do not delete old or real environments. Stop Codespaces when done.
