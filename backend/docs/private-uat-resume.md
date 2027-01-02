# Resume the existing private US testing environment

This is a **synthetic user-acceptance test (UAT)** runbook, not production
hosting or an instruction to deploy a new environment. The verified test
revision is [87efbe1](https://github.com/vivekraj2205/VenueLookup/tree/87efbe1ff7ab8210b09552b1bbd1e2445d1ae461)
on `test/private-codespaces-us-v20`. It is deliberately separate from the
product PR and the public sample demo. Never switch its checkout to the
product branch as part of troubleshooting.

## Browser-only recovery (preferred)

1. Sign into the account that owns the existing Codespace. Open
   [Your Codespaces](https://github.com/codespaces) and select the existing
   VenueLookup Codespace by its name, not **New codespace**. Confirm the repo
   and private UAT branch. The list itself is not the editor.
2. Wait for the online VS Code editor to finish connecting, including the
   remote status indicator. The test branch configures a startup hook,
   [postStartCommand](https://github.com/vivekraj2205/VenueLookup/blob/87efbe1ff7ab8210b09552b1bbd1e2445d1ae461/.devcontainer/devcontainer.json).
   The hook should start the services; do not run a duplicate startup while
   it is still working.
3. Open the editor's **Ports** tab. Check that ports **8081** (customer and
   guide), **8082** (owner) and **8083** (admin) show a running nginx process,
   and that their visibility is **Private**. Do not change them to Public.
   The obsolete 8080 preview is not required and must not be resurrected.
4. Use the actual forwarded HTTPS address shown for each of the three ports.
   Open each address with `/health` appended, in the authenticated browser.
   Expect JSON with `"status":"UP"`. Then open the 8081 address with
   `/uat/` appended; the private guide should give access to all three
   roles. Do not paste guide credentials into issue reports. These checks
   do not require signing in to any application account or changing data.

A 404 on a previously working private tunnel does not by itself diagnose the
database. Confirm editor connection, port forwarding, private visibility and
GitHub account first. Do not create another Codespace or rebuild/delete the
container in an attempt to fix a 404.

See [GitHub's restart help](https://docs.github.com/en/codespaces/developing-in-a-codespace/stopping-and-starting-a-codespace).

## Guarded operator recovery (only if startup failed)

If the editor is ready but the service is not, use its remote terminal with
operator authorization. The following preflight is intentionally strict for
the exact test revision above. It checks the repository, current revision,
existing database, original secrets file, completed fixture marker, database
certificate and existing application artifacts. It never prints secret values
or reads application records. Do not run it on a different branch or a new
container; do not work around a failed check by creating empty files.

```bash
(
  set -eu
  cd /workspaces/VenueLookup
  root="$HOME/.venuelookup-uat-us-v20"
  expected=87efbe1ff7ab8210b09552b1bbd1e2445d1ae461
  test "${CODESPACES:-}" = true
  test "$(git rev-parse HEAD)" = "$expected"
  git diff --quiet
  git diff --cached --quiet
  test -s "$root/db/PG_VERSION"
  test -s "$root/fixtures.json"
  test -s "$root/secrets"
  test -s "$root/db/cert.pem"
  test -s "$root/db/key.pem"
  test -s "$root/trust.jks"
  openssl x509 -in "$root/db/cert.pem" -checkend 0 -noout
  test "$(cat "$root/revision")" = "$expected"
  test -s "$root/app.jar"
  for role in customer owner admin; do
    test -s "$root/$role/index.html"
  done
  echo "Existing test state and exact artifacts found; resuming services."
  bash .devcontainer/start-uat.sh
)
```

The pinned [startup script](https://github.com/vivekraj2205/VenueLookup/blob/87efbe1ff7ab8210b09552b1bbd1e2445d1ae461/.devcontainer/start-uat.sh)
reuses an existing PostgreSQL cluster, saved secrets and correct-revision
artifacts. Its [fixture script](https://github.com/vivekraj2205/VenueLookup/blob/87efbe1ff7ab8210b09552b1bbd1e2445d1ae461/.devcontainer/seed-uat.py)
exits when the completed fixture marker exists. A process lock prevents
simultaneous starts. If setup is already running, wait for it; don't remove
the lock or kill arbitrary processes. Use the full preflight even on a
machine that was previously healthy.

If any preflight check fails, **stop** and investigate before another
startup. The database and image state must be preserved; missing or expired
certificate material, missing fixture markers or mismatched artifacts need a
separate authorized recovery plan. Do not use `initdb`, delete state, re-seed,
regenerate the account passwords, enable the dev profile, or run the
disposable test harness against this environment.

After startup, repeat all three authenticated forwarded health checks and
verify the guide. Report the exact symptom and role/port if it fails, without
including credentials, invitation codes, account contents or raw private
briefs. Keep any needed logs restricted to the operator.

## Observed recovery and limits

On Jan 2, 2027, the private guide returned 404 for the tester. With authorized
access, opening the existing active Codespace in the browser and waiting for
the editor to finish connecting restored the forwarded ports. All three ports
showed nginx running and Private visibility; each real forwarded health route
returned UP and the US V20 guide loaded. No manual startup command,
database reset, new Codespace, source update or billing change was performed.
This validates the browser resume path; the guarded manual fallback above was
reviewed against the pinned scripts but was **not** needed or exercised on the
live database. It is not a backup or data-integrity restoration test.

Keep the existing zero-paid-usage cap and stop the Codespace from its
management page when testing is finished. Closing the browser alone does not
necessarily stop consumption. Do not authorize billed overages. Codespaces
can time out, reach quota or be removed; this is not an always-on production
host. Home-directory runtime state is not a substitute for a durable,
encrypted backup, and a container rebuild is outside this recovery procedure.
Use the [backup and restore runbook](backup-restore.md) for the separate
production-oriented recovery design.

No new test environment, live data, credential change or public deployment
is authorized by this document.
