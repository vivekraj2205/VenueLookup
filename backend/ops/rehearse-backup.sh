#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
# Disposable synthetic data ONLY; never run against real records.
: "${PG_BIN:?Set PG_BIN to your PostgreSQL server bin directory}"
: "${PG_CLIENT_BIN:=$PG_BIN}"
: "${JAVA_HOME:?Set JAVA_HOME to a Java 21 JDK}"
test -s backend/target/venuelookup-backend-0.0.1-SNAPSHOT.jar
ROOT=$(mktemp -d /tmp/venue-backup-qa.XXXXXX)
chmod 700 "$ROOT"
PGBIN=$PG_BIN
export PATH="$PG_CLIENT_BIN:$JAVA_HOME/bin:$PATH"
unset PGSERVICE PGSERVICEFILE PGHOSTADDR PGPASSWORD PGPASSFILE PGOPTIONS
export PGHOST=localhost PGPORT=15441 PGUSER=pilot PGDATABASE=postgres PGSSLMODE=verify-full PGSSLROOTCERT="$ROOT/cert.pem"
APP_PID=
cleanup(){ if [ -n "$APP_PID" ]; then kill "$APP_PID" 2>/dev/null || true; wait "$APP_PID" 2>/dev/null || true; fi; "$PGBIN/pg_ctl" -D "$ROOT/db" -m immediate -w stop >/dev/null 2>&1 || true; rm -rf "$ROOT"; }
trap cleanup EXIT
mkdir -m 700 "$ROOT/images" "$ROOT/work" "$ROOT/backups" "$ROOT/quarantine"
openssl req -x509 -nodes -newkey rsa:2048 -days 1 -subj '/CN=localhost' -addext 'subjectAltName=DNS:localhost,IP:127.0.0.1' -keyout "$ROOT/key.pem" -out "$ROOT/cert.pem" >/dev/null 2>&1
"$PGBIN/initdb" -A trust --encoding=UTF8 --no-locale -U pilot -D "$ROOT/db" >/dev/null
cp "$ROOT/cert.pem" "$ROOT/db/cert.pem"; cp "$ROOT/key.pem" "$ROOT/db/key.pem"; chmod 600 "$ROOT/db/key.pem"
"$PGBIN/pg_ctl" -D "$ROOT/db" -l "$ROOT/postgres.log" -o "-c ssl=on -c ssl_cert_file=cert.pem -c ssl_key_file=key.pem -p 15441 -h 127.0.0.1 -c unix_socket_directories=''" -w start
keytool -importcert -noprompt -alias local -file "$ROOT/cert.pem" -keystore "$ROOT/trust.jks" -storepass localtest >/dev/null
createdb source
export SPRING_PROFILES_ACTIVE=pilot PORT=18089 SERVER_ADDRESS=127.0.0.1 IMAGE_STORAGE_PROVIDER=local DB_USERNAME=pilot DB_PASSWORD=local-only JWT_SECRET_BASE64=$(openssl rand -base64 32) INITIAL_ADMIN_EMAIL=qa-admin@example.test INITIAL_ADMIN_PASSWORD=local-only-admin-123 CORS_ALLOWED_ORIGINS=https://localhost:5173
if [ "${OPERATOR_BROWSER_SMOKE:-0}" = 1 ] || [ "${BUDGET_BROWSER_SMOKE:-0}" = 1 ] || [ "${OWNER_BROWSER_SMOKE:-0}" = 1 ] || [ "${ADMIN_BROWSER_SMOKE:-0}" = 1 ]; then export CORS_ALLOWED_ORIGINS=https://127.0.0.1:18765; fi
if [ "${INTEGRATED_BROWSER_SMOKE:-0}" = 1 ]; then export CORS_ALLOWED_ORIGINS=https://127.0.0.1:18765,https://127.0.0.1:18766,https://127.0.0.1:18767; fi
start_app() {
 export DB_URL="jdbc:postgresql://localhost:15441/$1?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory" IMAGE_STORAGE_LOCAL_PATH="$2"
 java -Djavax.net.ssl.trustStore="$ROOT/trust.jks" -Djavax.net.ssl.trustStorePassword=localtest -jar backend/target/venuelookup-backend-0.0.1-SNAPSHOT.jar > "$ROOT/app.log" 2>&1 &
 APP_PID=$!
 for i in $(seq 1 180); do if curl --noproxy '*' -fsS http://127.0.0.1:18089/actuator/health 2>/dev/null | grep -q UP; then return; fi; if ! kill -0 "$APP_PID" 2>/dev/null; then tail -40 "$ROOT/app.log"; return 1; fi; sleep 1; done
 tail -40 "$ROOT/app.log"; return 1
}
stop_app(){ kill "$APP_PID"; wait "$APP_PID" || true; APP_PID=; }
start_app source "$ROOT/images"
export PGDATABASE=source
psql -X -v ON_ERROR_STOP=1 <<'SQL'
INSERT INTO users(id,email,display_name,role,password_hash)
SELECT id,mail,label,role,(SELECT password_hash FROM users WHERE email='qa-admin@example.test')
FROM (VALUES
 ('11111111-1111-1111-1111-111111111111'::uuid,'qa-customer@example.test','Customer','CUSTOMER'),
 ('22222222-2222-2222-2222-222222222222'::uuid,'qa-erase@example.test','Erase','CUSTOMER'),
 ('33333333-3333-3333-3333-333333333333'::uuid,'qa-owner@example.test','Owner','OWNER'),
 ('12121212-1212-1212-1212-121212121212'::uuid,'qa-fresh@example.test','Fresh Customer','CUSTOMER')) as u(id,mail,label,role);
INSERT INTO venue_owner_profiles(id,user_id,business_name) VALUES ('44444444-4444-4444-4444-444444444444','33333333-3333-3333-3333-333333333333','Synthetic owner');
INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,country_code,description,pricing_unit,price,capacity,indoor,status)
VALUES ('55555555-5555-5555-5555-555555555555','44444444-4444-4444-4444-444444444444','Synthetic Restore Hall','Loft','Test address','Miami','FL','US','Synthetic restore fixture','HOUR',100,80,true,'APPROVED');
INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,country_code,description,pricing_unit,price,capacity,indoor,status)
VALUES ('dddddddd-dddd-dddd-dddd-dddddddddddd','44444444-4444-4444-4444-444444444444','Synthetic Unknown Budget Hall','Loft','Test address','Miami','FL','US','Synthetic unknown budget fixture','HOUR',100,80,true,'APPROVED');
INSERT INTO venue_event_types(venue_id,event_type) VALUES ('55555555-5555-5555-5555-555555555555','Corporate Event'),('dddddddd-dddd-dddd-dddd-dddddddddddd','Corporate Event');
INSERT INTO venue_amenities(id,venue_id,amenity_name) VALUES (gen_random_uuid(),'55555555-5555-5555-5555-555555555555','Pool'),(gen_random_uuid(),'dddddddd-dddd-dddd-dddd-dddddddddddd','Pool');
INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,description,pricing_unit,price,capacity,indoor,status)
VALUES ('99999999-aaaa-bbbb-cccc-dddddddddddd','44444444-4444-4444-4444-444444444444','Synthetic legacy unclassified Hall','Loft','Test address','Miami','FL','Legacy fixture, not US inventory','HOUR',100,80,true,'APPROVED');
INSERT INTO venue_images(id,venue_id,image_url,alt_text,storage_key) VALUES ('66666666-6666-6666-6666-666666666666','55555555-5555-5555-5555-555555555555','/api/v1/images/66666666-6666-6666-6666-666666666666.png','Synthetic image','66666666-6666-6666-6666-666666666666.png');
INSERT INTO enquiry_drafts(customer_id,reference,venue_id,event_date,guest_count) VALUES
('11111111-1111-1111-1111-111111111111','77777777-7777-7777-7777-777777777777','55555555-5555-5555-5555-555555555555',current_date+30,40),
('22222222-2222-2222-2222-222222222222','88888888-8888-8888-8888-888888888888','55555555-5555-5555-5555-555555555555',current_date+30,30);
INSERT INTO enquiry_review_requests(reference,customer_id,request_key,draft_reference,venue_id,event_date,guest_count,layout,outside_catering_required,status,reviewed_at)
VALUES ('aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa','11111111-1111-1111-1111-111111111111','bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb','77777777-7777-7777-7777-777777777777','55555555-5555-5555-5555-555555555555',current_date+30,40,'UNSPECIFIED',false,'CHECKED',now());
INSERT INTO enquiry_owner_verifications(id,venue_id,owner_profile_id) VALUES ('cccccccc-cccc-cccc-cccc-cccccccccccc','55555555-5555-5555-5555-555555555555','44444444-4444-4444-4444-444444444444');
INSERT INTO enquiry_owner_verifications(id,venue_id,owner_profile_id) VALUES ('bbbbbbbb-cccc-dddd-eeee-ffffffffffff','99999999-aaaa-bbbb-cccc-dddddddddddd','44444444-4444-4444-4444-444444444444');
INSERT INTO venue_budget_floors(venue_id,verification_id,minimum_total_inr,source_url,reviewed_on)
VALUES ('99999999-aaaa-bbbb-cccc-dddddddddddd','bbbbbbbb-cccc-dddd-eeee-ffffffffffff',12345,'https://example.test/legacy-inr',current_date);
INSERT INTO venue_usd_budget_floors(venue_id,verification_id,minimum_total_usd_cents,source_url,reviewed_on)
VALUES ('55555555-5555-5555-5555-555555555555','cccccccc-cccc-cccc-cccc-cccccccccccc',50000,'https://example.test/synthetic-budget',current_date);
INSERT INTO enquiry_owner_shares(review_reference,verification_id) VALUES ('aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa','cccccccc-cccc-cccc-cccc-cccccccccccc');
INSERT INTO pilot_registration_invites VALUES (repeat('a',64),'qa-invite@example.test','CUSTOMER',now()+interval '1 hour');
SQL
printf '%s' 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aZ1sAAAAASUVORK5CYII=' | base64 -d > "$ROOT/images/66666666-6666-6666-6666-666666666666.png"
printf 'unreferenced synthetic' > "$ROOT/images/99999999-9999-9999-9999-999999999999.png"
login(){ curl --noproxy '*' -fsS -H 'Content-Type: application/json' --data "{\"email\":\"$1\",\"password\":\"local-only-admin-123\"}" http://127.0.0.1:18089/api/v1/auth/login | python -c 'import json,sys; print(json.load(sys.stdin)["accessToken"])'; }
if [ "${BUDGET_BROWSER_SMOKE:-0}" = 1 ]; then REAL_SMOKE_API=http://127.0.0.1:18089 node frontend-ops/smoke-budget.cjs; fi
if [ "${OPERATOR_BROWSER_SMOKE:-0}" = 1 ]; then REAL_SMOKE_API=http://127.0.0.1:18089 node frontend-ops/smoke-operator.cjs; fi
if [ "${OWNER_BROWSER_SMOKE:-0}" = 1 ]; then
  psql -X -v ON_ERROR_STOP=1 <<'SQL'
INSERT INTO users(id,email,display_name,role,password_hash)
SELECT '30303030-3030-3030-3030-303030303030','qa-other-owner@example.test','Other Synthetic Owner','OWNER',password_hash FROM users WHERE email='qa-admin@example.test';
INSERT INTO venue_owner_profiles(id,user_id,business_name) VALUES ('40404040-4040-4040-4040-404040404040','30303030-3030-3030-3030-303030303030','Other synthetic owner');
INSERT INTO venue_fit_facts(venue_id,banquet_capacity,capacity_source_url,reviewed_on)
VALUES ('55555555-5555-5555-5555-555555555555',60,'https://example.test/synthetic-capacity',current_date);
UPDATE enquiry_review_requests SET layout='BANQUET' WHERE reference='aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa';
SQL
  REAL_SMOKE_API=http://127.0.0.1:18089 node frontend-ops/smoke-owner.cjs
  # Owner smoke intentionally changes only disposable data. Run separately from backup counts.
  exit 0
fi
if [ "${ADMIN_BROWSER_SMOKE:-0}" = 1 ]; then
  REAL_SMOKE_API=http://127.0.0.1:18089 node frontend-ops/smoke-admin.cjs
  exit 0
fi
if [ "${INTEGRATED_BROWSER_SMOKE:-0}" = 1 ]; then
  psql -X -v ON_ERROR_STOP=1 <<'SQL'
INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,country_code,description,pricing_unit,price,capacity,indoor,status)
VALUES ('a1000000-0000-4000-8000-000000000001','44444444-4444-4444-4444-444444444444','Synthetic Austin Over Budget','Meeting room','Test address 1','Austin','TX','US','Business meeting','HOUR',100,50,true,'APPROVED'),
('a1000000-0000-4000-8000-000000000002','44444444-4444-4444-4444-444444444444','Synthetic Austin Unknown Budget','Meeting room','Test address 2','Austin','TX','US','Business meeting','HOUR',100,50,true,'APPROVED');
INSERT INTO venue_event_types(venue_id,event_type) VALUES ('a1000000-0000-4000-8000-000000000001','Corporate Event'),('a1000000-0000-4000-8000-000000000002','Corporate Event');
INSERT INTO enquiry_owner_verifications(id,venue_id,owner_profile_id) VALUES ('a2000000-0000-4000-8000-000000000001','a1000000-0000-4000-8000-000000000001','44444444-4444-4444-4444-444444444444');
INSERT INTO venue_usd_budget_floors(venue_id,verification_id,minimum_total_usd_cents,source_url,reviewed_on) VALUES ('a1000000-0000-4000-8000-000000000001','a2000000-0000-4000-8000-000000000001',250100,'https://example.test/over-budget',current_date);
INSERT INTO venue_fit_facts(venue_id,outside_catering_policy,catering_source_url,reviewed_on)
VALUES ('a1000000-0000-4000-8000-000000000001','NOT_ALLOWED','https://example.test/no-outside-catering',current_date);
INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,country_code,description,pricing_unit,price,capacity,indoor,status)
SELECT gen_random_uuid(),'44444444-4444-4444-4444-444444444444',
  CASE WHEN n=90 THEN 'Synthetic Z Telescope Terrace' ELSE 'Synthetic Boulder Room '||lpad(n::text,2,'0') END,
  'Event space','Synthetic address '||n,'Boulder','CO','US',
  CASE WHEN n=90 THEN 'Astrophotography rooftop telescopes' ELSE 'General event room' END,
  'HOUR',100,60,true,'APPROVED' FROM generate_series(1,90) n;
INSERT INTO venue_event_types(venue_id,event_type) SELECT id,'Workshop' FROM venues WHERE city='Boulder' AND state_code='CO' AND country_code='US';
SQL
  # Real pinned vectors for the large bounded pool, using only disposable approved public text.
  : "${MODEL_DIR:?set pinned model assets directory for integrated coverage smoke}"
  "${EMBED_PYTHON:-python3}" backend/ops/precompute_search_embeddings.py "$MODEL_DIR" --limit 200 --apply
  # Distinct city with >90 eligible and no cached vectors. Prove fallback and visible truncation.
  psql -X -v ON_ERROR_STOP=1 <<'SQL'
INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,country_code,description,pricing_unit,price,capacity,indoor,status)
SELECT gen_random_uuid(),'44444444-4444-4444-4444-444444444444','Synthetic Denver Room '||lpad(n::text,2,'0'),
  'Event space','Synthetic address '||n,'Denver','CO','US',
  CASE WHEN n=75 THEN 'Vintage jazz saxophone performance' ELSE 'General event room '||n END,
  'HOUR',100,60,true,'APPROVED' FROM generate_series(1,91) n;
INSERT INTO venue_event_types(venue_id,event_type) SELECT id,'Workshop' FROM venues WHERE city='Denver' AND state_code='CO' AND country_code='US';
SQL
  REAL_SMOKE_API=http://127.0.0.1:18089 node frontend-ops/smoke-integrated.cjs
  exit 0
fi
OLD=$(login qa-customer@example.test)
stop_app
age-keygen -o "$ROOT/identity.txt" >/dev/null 2>&1
FP=$(age-keygen -y "$ROOT/identity.txt")
# Simulate missing referenced image, ensure no encrypted output is published.
mv "$ROOT/images/66666666-6666-6666-6666-666666666666.png" "$ROOT/missing"
if python3 backend/ops/pilot_backup.py backup --writers-stopped --images "$ROOT/images" --work "$ROOT/work" --output "$ROOT/backups/missing.age" --recipient "$FP"; then exit 1; fi
test ! -e "$ROOT/backups/missing.age"
mv "$ROOT/missing" "$ROOT/images/66666666-6666-6666-6666-666666666666.png"
python3 backend/ops/pilot_backup.py backup --writers-stopped --images "$ROOT/images" --work "$ROOT/work" --output "$ROOT/backups/test.age" --recipient "$FP"
SHA=$(sha256sum "$ROOT/backups/test.age" | cut -d' ' -f1)
# A wrong expected digest must not expose files.
if python3 backend/ops/pilot_backup.py stage --identity "$ROOT/identity.txt" --backup "$ROOT/backups/test.age" --sha256 "$(printf '%064d' 0)" --destination "$ROOT/quarantine/rejected"; then exit 1; fi
test ! -e "$ROOT/quarantine/rejected"
python3 backend/ops/pilot_backup.py stage --identity "$ROOT/identity.txt" --backup "$ROOT/backups/test.age" --sha256 "$SHA" --destination "$ROOT/quarantine/restore"
test "$(stat -c %a "$ROOT/backups/test.age")" = 600
test "$(stat -c %a "$ROOT/quarantine/restore")" = 700
cmp "$ROOT/images/66666666-6666-6666-6666-666666666666.png" "$ROOT/quarantine/restore/images/66666666-6666-6666-6666-666666666666.png"
test ! -e "$ROOT/quarantine/restore/images/99999999-9999-9999-9999-999999999999.png"
PGDATABASE=postgres createdb restored
export PGDATABASE=restored
pg_restore --dbname "$PGDATABASE" --no-password --exit-on-error --single-transaction --no-owner --no-privileges "$ROOT/quarantine/restore/database.dump"
test "$(psql -Atc 'SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL')" = 20
test "$(psql -Atc 'SELECT count(*) FROM enquiry_drafts')" = 2
test "$(psql -Atc 'SELECT count(*) FROM enquiry_owner_shares')" = 1
test "$(psql -Atc 'SELECT minimum_total_usd_cents FROM venue_usd_budget_floors')" = 50000
test "$(psql -Atc 'SELECT minimum_total_inr FROM venue_budget_floors')" = 12345
# Replay a synthetic post-capture erasure in quarantine and revoke restored credentials.
psql -X -v ON_ERROR_STOP=1 <<'SQL'
DELETE FROM users WHERE id='22222222-2222-2222-2222-222222222222';
DELETE FROM pilot_registration_invites;
DELETE FROM pilot_customer_recovery;
DELETE FROM enquiry_owner_shares;
DELETE FROM venue_budget_floors; -- Legacy INR evidence is never imported into USD.
DELETE FROM venue_usd_budget_floors; -- Price floors require fresh independent review after restore.
UPDATE users SET credential_version=gen_random_uuid();
SQL
test "$(psql -Atc 'SELECT count(*) FROM enquiry_drafts')" = 1
test "$(psql -Atc 'SELECT count(*) FROM pilot_registration_invites')" = 0
test "$(psql -Atc 'SELECT count(*) FROM enquiry_owner_shares')" = 0
test "$(psql -Atc 'SELECT count(*) FROM venue_usd_budget_floors')" = 0
export JWT_SECRET_BASE64=$(openssl rand -base64 32)
start_app restored "$ROOT/quarantine/restore/images"
test "$(curl --noproxy '*' -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $OLD" http://127.0.0.1:18089/api/v1/enquiry-draft)" = 401
NEW=$(login qa-customer@example.test)
OWNER=$(login qa-owner@example.test)
test "$(curl --noproxy '*' -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $OWNER" http://127.0.0.1:18089/api/v1/enquiry-draft)" = 403
curl --noproxy '*' -fsS -H "Authorization: Bearer $NEW" http://127.0.0.1:18089/api/v1/enquiry-draft | grep -q '77777777-7777-7777-7777-777777777777'
test "$(curl --noproxy '*' -s -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' --data '{"email":"qa-erase@example.test","password":"local-only-admin-123"}' http://127.0.0.1:18089/api/v1/auth/login)" = 401
curl --noproxy '*' -fsS http://127.0.0.1:18089/api/v1/images/66666666-6666-6666-6666-666666666666.png -o "$ROOT/restored-image.png"
cmp "$ROOT/restored-image.png" "$ROOT/images/66666666-6666-6666-6666-666666666666.png"
echo 'PASS: encrypted backup, strict staging, V1-V20 restore, erasure replay, old JWT rejection, surviving private draft and exact image via API'
