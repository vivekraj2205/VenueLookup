# Zero-cost hosted preview (not public production)

The pilot is a single Java API instance, a durable PostgreSQL database and a
static React site. The sample GitHub Pages site remains unchanged and must
not be used for commercial service. No model API is necessary for the
deterministic reviewed search.

## Candidate services (reviewed December 2026)

- [Cloudflare Pages limits](https://developers.cloudflare.com/pages/platform/limits/):
  static build, HTTPS, no Java server. Use the free tier only after confirming
  current commercial-use and quota terms. Set build command `npm run build`,
  output `dist`, Node 24, `VITE_PUBLIC_BASE=/` and
  `VITE_PILOT_MODE=1` and `VITE_ENQUIRY_API_ORIGIN=https://<actual-api-host>`. Do not put secrets
  in VITE_ variables. Keep the preview access-restricted until launch review.
  The build emits Cloudflare Pages `_headers` with a fixed API `connect-src`,
  no third-party scripts or fonts, no framing and no referrer. For other static
  hosts configure equivalent response headers; verify actual HTTP headers and
  browser operation before use. Do not assume the metadata is honored elsewhere.
- [Oracle Always Free compute](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier.htm):
  candidate for one Java 21 VM (ARM64 or AMD64) and a persistent image
  directory. Capacity, home region, registration and idle reclamation can
  prevent deployment; no paid upgrade or auto-billing without owner approval.
- [Neon free plan](https://neon.com/docs/introduction/plans) is a candidate
  for PostgreSQL with bounded pooling. Confirm quotas, extension availability
  (`btree_gist` required by the existing booking migration), actual migration
  execution, credentials and recovery on the real provider. Never put a
  database endpoint or credential in frontend code.
- [Render free compute](https://render.com/docs/free) is for test/preview,
  not production. Its 512 MB service sleeps and has no persistent image
  volume. Free database expires; no payment method means quota exhaustion
  suspends service rather than allowing billable overage. This local-image
  build is **not** safe on an ephemeral disk. Koyeb free also is a test tier.
  Do not use trial credits or chargeable storage as launch foundations.

Do not create accounts, hosts, billing arrangements or public endpoints in
this milestone. A zero-cost available deployment is not yet established.

## Package and run on a restricted VM

```sh
cd backend
./mvnw -B verify
# Provision an existing durable, private directory owned by an unprivileged
# service account. Use a reverse proxy for HTTPS (do not expose Java's port).
export SPRING_PROFILES_ACTIVE=pilot
export PORT=8080
export SERVER_ADDRESS=127.0.0.1
export DB_URL='jdbc:postgresql://<db-host>/<db-name>?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory'
export DB_USERNAME='<application-role>'
# Supply DB_PASSWORD, JWT_SECRET_BASE64 through secret storage; never
# paste secret values into scripts, logs, commits or client environment.
export CORS_ALLOWED_ORIGINS='https://<exact-preview-host>'
export IMAGE_STORAGE_PROVIDER=local
export IMAGE_STORAGE_LOCAL_PATH='/var/lib/venuelookup/images'
java -Xmx384m -XX:MaxMetaspaceSize=192m \
  -jar target/venuelookup-backend-0.0.1-SNAPSHOT.jar
```

The bounded JVM settings are starting points for a VM with at least 1 GB
RAM, not a guarantee of fit on a 512 MB host. Measure steady-state RSS,
cold start and concurrent requests before launch. `pilot` sets a five
connection DB pool, 24 HTTP worker threads, finite accept queue, smaller
uploads, graceful shutdown, only health exposed via Actuator, and disables
Swagger/OpenAPI. Startup refuses dev seeding, unsafe DB TLS, wildcard or
non-HTTPS origins, missing credentials or non-writable/nonabsolute
image storage. An existing directory is not proof of durability; the
operator must provision a persistent mount and backup. No forwarded
headers are trusted by the Java server; the reverse proxy should strip
untrusted forwarded headers and impose body size/time/rate limits,
especially on login, registration, shortlist and image endpoints.

The application guard limits transport-address traffic to 180 requests/minute
(600 total/minute), 12 in progress, 3 image reads and 1 image upload concurrently.
Authentication/password-change routes have the stricter 12/peer and 60/global
minute cap. These fixed windows reset on restart and are not a distributed
limiter. Clients behind a single proxy share its address. Enforce real client
limits at the trusted proxy, without passing user-controlled forwarded headers.
Reject compressed and chunked upstream bodies, buffer and cap payloads at
64 KiB normally or 6 MiB for multipart image upload, cap query strings at 4096
characters, and use finite header/body/read/idle timeouts. Do not expose Java
directly to untrusted Internet clients; CORS preflights also need edge protection.
Use no-store on API images; a storage key alone never authorizes access.
Approved listings are public; only the owning account or administrator may
read unpublished images with a valid bearer token; orphaned storage is denied.
Previously downloaded or cached bytes cannot be recalled.

### Standalone direct TLS edge

Use [pilot-nginx.conf](../ops/pilot-nginx.conf) on an approved, persistent
VM with the security-patched nginx release. As of Dec 26, 2026, upstream
stable 1.30.9+ or mainline 1.31.11+ (or a documented vendor backport)
addresses [CVE-2026-141128 and related fixes](https://nginx.org/en/security_advisories.html).
[Debian's tracker](https://security-tracker.debian.org/tracker/CVE-2026-141128)
still flags Trixie's 1.26.3-3+deb13u12 for the TLS issue; do not deploy it
publicly merely because it passes a local configuration test. Check the
actual host's distribution security advisories again before launch. CI
uses the runner package only for disposable loopback testing. Replace the four placeholders with the actual API DNS name (no scheme
or port), bind address/port (normally `0.0.0.0:443`, plus an independently
configured IPv6 listener if needed), and absolute PEM certificate/key
paths. Do not use the local self-signed test certificate on a public host.
Provision certificate issuance and renewal separately, verify the hostname
and chain, and test renewal/reload. Give the proxy a private 0700 runtime
prefix with writable temp/log/PID paths and certificate read access, separate
from the database, API secrets and image directory. Keep any capability to
bind a privileged port limited to the service; don't make the app root.
Run `nginx -e stderr -p /var/lib/venuelookup-proxy/ -c /etc/venuelookup/pilot-nginx.conf -t`
before starting/reloading the dedicated service; don't overwrite an existing
system web server. Firewall off port 8080 from the network. On the VM, the
Java server must bind only to 127.0.0.1; this config is not usable as-is
behind an untrusted CDN or another load balancer.

The proxy uses TLS 1.2/1.3, rejects mismatched Host and non-API routes
(except status-only health), filters encoded bodies, transfer framing,
oversized queries, unexpected multipart, and buffers bounded bodies before
forwarding. It removes standard forwarding/real-IP headers and uses the
actual transport IP for rate and connection limits. It enforces 120/min
per IP and 150/min at the edge (burst 10), 10/min for authentication
routes (burst 2), up to 8/12 connections after headers, fixed worker and
header/body/idle/upstream timeouts; Java retains its independent limits.
These are small-pilot defaults, not distributed abuse protection or
large-load guarantees. Rate responses emitted by nginx carry Retry-After
and no-store; edge errors do not automatically receive application CORS
headers, so the browser may show a generic network failure. Do not
increase limits or expose the upstream to work around this. Access
logging is disabled; protect/rotate the error log and never put tokens,
credentials or personal details in a URL. Configure an independently
managed firewall and monitoring; connection limits apply after headers,
and timeout limits are inactivity limits, not complete-request deadlines.

Rehearse locally against a newly created synthetic TLS PostgreSQL instance
and the packaged application:

```sh
cd backend && ./mvnw -B verify && cd ..
PG_BIN=/usr/lib/postgresql/17/bin NGINX_BIN=/usr/sbin/nginx bash backend/ops/rehearse-proxy.sh
```

The rehearsal uses loopback-only ports 8080, 15441 and 18443, temporary
certificates and test credentials, verifies actual TLS, CORS, security
boundaries and bounded bursts, then stops its own processes and removes
the temporary files. Never run it against a live database or endpoint.
Local Dec 26 rehearsal with upstream nginx 1.30.9, PostgreSQL 17.12 and the
unchanged packaged Spring Boot backend passed; all 16 migrations ran, and
a 24-request local burst accepted 10 requests, throttled 14 with 429 and
recovered. With the documented JVM bounds, one measured app startup was
29 seconds (~377 MiB RSS), rising to ~380 MiB after that small burst.
That is not a capacity or latency benchmark and excludes nginx, PostgreSQL
and OS memory. Provider network, quotas, certificate renewal, deployment
memory and persistent storage still need independent live verification.

Use a public-CA database certificate trusted by Java's JVM trust store.
See [release decision and hosting gates](release-readiness.md) before provisioning.
See [Neon secure connections](https://neon.com/docs/connect/connect-securely).
Example credentials and hosts above are placeholders. Port 8080 is
loopback-only in this configuration. Do not run the application as root.

## Private Codespaces test recovery

For the separate synthetic UAT environment, follow the [private resume runbook](private-uat-resume.md). It preserves the existing test state and verifies the three private forwarded services. This is not a production hosting option.

## Operator and retention workflow

Use the [review operator guide](review-operator.md) from an authorized, private
API client; do not place admin or owner tokens in the frontend build. Customer
and owner signup require an independently issued, expiring invitation tied to
the recipient email and role. Invitations are consumed transactionally and are
not automatic email verification. Auth POST admission is rate- and concurrency-
limited per process; retain upstream limits. Use the operator-mediated customer recovery procedure in the review guide;
keep access limited until identity verification and recovery operations are rehearsed.
Retention runs in bounded batches after one minute and hourly thereafter during
uptime. Monitor execution and backlog; sleeping or stopped services cannot
promise a deletion deadline. Establish backup expiration and recovery controls.

## Release gates

- Run the full test suite and builds, audit Java/npm dependencies and verify
  exact revision CI. Check real TLS database migration and validation against a
  disposable test database before touching the durable DB.
- Test the exact approved origin, verify disallowed CORS origins do not receive
  access headers, and verify authenticated endpoints cannot expose others'
  drafts. Inspect developer docs and health exposure. Rate-limit at the edge.
- Use the [encrypted backup and quarantine recovery guide](backup-restore.md)
  for PostgreSQL and images; rehearse rollback before migrating. Monitor DB/storage quotas,
  API errors and memory; stop or degrade gracefully at limits instead of
  enabling paid overages.
- A real public site still requires source-backed venue coverage, owner
  consent and review controls, real enquiry routing, privacy and deletion,
  secure deployment, backup/restore, and live operating checks. No demo
  booking or simulated payment flows should be presented as live services.

The pilot profile is a compatibility and safety improvement, not a production
release or a claim that a commercial ₹0 host has been provisioned.
