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

Use a public-CA database certificate trusted by Java's JVM trust store.
See [release decision and hosting gates](release-readiness.md) before provisioning.
See [Neon secure connections](https://neon.com/docs/connect/connect-securely).
Example credentials and hosts above are placeholders. Port 8080 is
loopback-only in this configuration. Do not run the application as root.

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
