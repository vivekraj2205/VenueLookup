# Restricted pilot backup and recovery

The pilot uses PostgreSQL plus a private local image volume. A database dump
alone is not a complete backup. This runbook applies only to the local-image
pilot; a future object-store deployment needs its own tested versioned export.
Do not run these commands against production until the operator has approved
the recovery policy and verified storage, permissions, and the restore drill.

## 1. Prepare

Use a PostgreSQL client matching the server's major version, Python 3.11+ and
age (X25519 recipient). Verify the backup recipient's full public key independently.
Keep the private decryption identity offline and separate from the backup host.
Generate it privately with age-keygen and use only its public recipient for backup.
Use private (0700), encrypted scratch storage, not a shared /tmp, and a
separate private backup destination. The utility briefly writes plaintext
in this scratch location; ordinary deletion is not secure SSD erasure.
Ensure adequate free space, and keep only encrypted artifacts off-host.
Never commit backups, passwords, keys, checksum ledgers or customer records.

Stop **all** application replicas, scheduling/retention jobs, uploads and
operator database writers. Confirm quiescence independently. The flag
does not stop processes; without this maintenance window a database snapshot
and files can diverge. Read-only traffic must not initiate writes. Set libpq
PGHOST, PGPORT, PGDATABASE, PGUSER, PGSSLMODE=verify-full, PGSSLROOTCERT and a
private PGPASSFILE or approved secret injection. Service aliases, hostaddr,
and database connection URIs are deliberately rejected. Use a direct PostgreSQL
connection (not a transaction-mode proxy). Never place credentials in argv.
Ensure the backup principal can read all application tables and sequences.

## 2. Back up

From the repository root, with real paths supplied privately:

```sh
python3 backend/ops/pilot_backup.py backup \
  --writers-stopped --images /private/images --work /encrypted/scratch \
  --output /private/backups/pilot-2026-12-26.age \
  --recipient FULL_VERIFIED_AGE_RECIPIENT
```

The operator supplies the full age public recipient, not an alias. The utility exports a
custom-format PostgreSQL dump without owner/ACL commands, copies **only**
referenced local image keys (fails on missing files or invalid keys), and
encrypts a manifest and data to the pinned recipient. It refuses overwrite,
symlinks and nonprivate directories. Keep the printed SHA-256 in an independently
authenticated off-host inventory, with capture time, repo revision, database
version, recipient public key and expiry. Encryption alone does not
authenticate who made a backup: compare the encrypted digest against that
trusted inventory. Confirm off-host readability before resuming writers.
Ensure the recipient/key is recoverable by rehearsing decryption.

For a limited pilot, start with daily and pre-migration backups, target a
24-hour recovery point and rehearse a four-hour recovery objective (targets,
not guarantees). Keep at most seven days of backups unless approved otherwise;
expire independently of the app scheduler, including provider-side copies.
Monitor capacity, missed backups and test restoration monthly; never enable
billable overflow. A storage quota or failed backup blocks expansion.

## 3. Restore only in quarantine

Use a different private network/instance/database, fresh role credentials and
storage. Do not reuse the live database URL, secrets, image directory or
frontend origin. The stage parent must be on encrypted private storage, and
the destination must not exist. Obtain the expected hash from the independent
inventory (not from an untrusted file adjacent to the backup).

```sh
python3 backend/ops/pilot_backup.py stage \
  --backup /private/backups/pilot-2026-12-26.age \
  --identity /private/offline/identity.txt \
  --sha256 TRUSTED_SHA256 --destination /encrypted/quarantine/restore-1
# After separately verifying libpq connects ONLY to the new empty database:
pg_restore --dbname "$PGDATABASE" --no-password --exit-on-error --single-transaction \
  --no-owner --no-privileges /encrypted/quarantine/restore-1/database.dump
```

The stage command checks the encrypted checksum, age authenticated encryption, strict archive
members and internal hashes. It never connects to a database or starts the
service. Use a fresh empty DB with required extensions available and a
least-privilege application role; reconfigure grants explicitly as needed.
Do not use --clean, --create or restore over a live DB. The database contains
historical roles/password hashes and private data: no public routes or owner
access until every following gate passes.

## 4. Privacy and verification gates

- Keep a minimal independent, encrypted deletion/revocation ledger outside
  the backup (account UUIDs, review/verification references, effective times,
  no customer free text). Record completed erasures before treating them as
  recoverable operations; reconcile the entire period since the capture,
  including expired data and venue/photo withdrawals. Restrict access, rotate
  and expire ledger entries only when no retained backup could resurrect them.
- Replay every post-capture account deletion, review withdrawal and venue/
  photo removal before exposure; verify affected rows and files actually
  disappear. Run normal retention checks. If any ledger or erasure evidence
  is unavailable, **do not expose restored private state**. An authorized
  operator must rebuild from current verified records rather than resurrect
  erased data. Existing app does not yet have an automated external ledger;
  the independent operator process must be established before real customers.
- In quarantine revoke all invitations, recovery codes and owner shares;
  rotate all credential generations and issue a new JWT signing secret.
  Treat verification and fact freshness as unconfirmed until independently
  reviewed where needed. Never replay consent or send notifications.
  Reconcile password changes/recovery and compromised credentials since the
  capture; invalidate restored passwords where that history is unavailable
  and require verified operator-mediated reset. Admin/owner reset remains
  a separate offline identity-verified operation. No old JWT may work.
- Compare Flyway histories, validate the exact deployed revision before
  applying newer migrations, verify counts and foreign keys, and compare
  every referenced image key/hash. Reject orphaned files; restore only
  current approved image keys. Test customer isolation, rejected old tokens,
  owner grant revocation and search against the restored copy.
- Run a packaged application against the quarantine DB over verified TLS,
  with the staged image directory, no real traffic. Confirm health, correct
  search/API responses and no notifications. Record exact revision, backup
  ID, elapsed time, test results and measured RPO/RTO. Operator approval
  is required before network switch. Retain the prior deployment until
  rollback is rehearsed; don't blindly run an older app against a newer
  schema or roll back by overwriting the live database.

Remove staged plaintext from encrypted scratch after the rehearsal, following
the storage provider's approved key/volume disposal policy. Never assume
backup restoration is a production guarantee or an automated disaster
recovery service.

Before any restored catalogue becomes searchable, clear the restored budget
floors (`DELETE FROM venue_budget_floors; DELETE FROM venue_usd_budget_floors;`) in quarantined restore state.
A backup may predate a price correction or revocation; independently re-review
the current exact venue/recipient and source before publishing a new floor.

## Synthetic local rehearsal

After Maven verifies/packages the current revision, run
`PG_BIN=/path/to/postgres/bin JAVA_HOME=/path/to/jdk21 bash backend/ops/rehearse-backup.sh`
on a disposable development machine with available loopback ports 15441 and
18089, PostgreSQL clients, age and OpenSSL. If clients are installed separately,
set PG_CLIENT_BIN. It creates and removes only its own synthetic cluster,
generates a disposable encryption key, tests missing image and incorrect
checksum rejection, verifies all 18 Flyway migrations, restores into a
separate database, replays a simulated account erasure, discards invites and
old credentials and checks the surviving draft and image through the packaged
API. Run in a clean environment without live service configuration or secrets.
This test does not establish a real external erasure ledger or production RTO.

For the optional real browser budget check, first build the isolated pilot
with `VITE_PUBLIC_BASE=/ VITE_PILOT_MODE=1
VITE_ENQUIRY_API_ORIGIN=https://api.example.org npm run build`, then run
the rehearsal with `BUDGET_BROWSER_SMOKE=1` and separately installed
Playwright/Chromium (set `CHROMIUM_EXECUTABLE` if needed). It verifies the
499.99/500.00 USD boundary and unknown-budget venue through the real
disposable API before backup, checks price evidence was captured in the
encrypted archive, and clears it in quarantine before restarting.
