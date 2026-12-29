#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
# Synthetic disposable TLS PG + real API, no live database or external inference.
: "${PG_BIN:?set server binary directory}"
: "${PG_CLIENT_BIN:?set psql binary directory}"
: "${MODEL_DIR:?set pinned model assets directory}"
: "${EMBED_PYTHON:=python3}"
export PATH="$PG_CLIENT_BIN:$PATH"
test -s backend/target/venuelookup-backend-0.0.1-SNAPSHOT.jar
ROOT=$(mktemp -d /tmp/venue-embedding-qa.XXXXXX)
chmod 700 "$ROOT"
APP_PID=
cleanup(){
  if [ -n "$APP_PID" ]; then kill "$APP_PID" 2>/dev/null || true; wait "$APP_PID" 2>/dev/null || true; fi
  "$PG_BIN/pg_ctl" -D "$ROOT/db" -m immediate -w stop >/dev/null 2>&1 || true
  rm -rf "$ROOT"
}
trap cleanup EXIT
python3 - <<'PY'
import socket
for port in (18081,15443):
    with socket.socket() as sock: sock.bind(('127.0.0.1',port))
PY
mkdir -m700 "$ROOT/images"
openssl req -x509 -nodes -newkey rsa:2048 -days 1 -subj '/CN=localhost' -addext 'subjectAltName=DNS:localhost,IP:127.0.0.1' -keyout "$ROOT/key.pem" -out "$ROOT/cert.pem" >/dev/null 2>&1
"$PG_BIN/initdb" -A trust --encoding=UTF8 --no-locale -U pilot -D "$ROOT/db" >/dev/null
cp "$ROOT/cert.pem" "$ROOT/db/cert.pem"; cp "$ROOT/key.pem" "$ROOT/db/key.pem"; chmod 600 "$ROOT/db/key.pem"
"$PG_BIN/pg_ctl" -D "$ROOT/db" -l "$ROOT/postgres.log" -o "-c ssl=on -c ssl_cert_file=cert.pem -c ssl_key_file=key.pem -p 15443 -h 127.0.0.1 -c unix_socket_directories=''" -w start
keytool -importcert -noprompt -alias local -file "$ROOT/cert.pem" -keystore "$ROOT/trust.jks" -storepass localtest >/dev/null
export SPRING_PROFILES_ACTIVE=pilot PORT=18081 SERVER_ADDRESS=127.0.0.1 IMAGE_STORAGE_PROVIDER=local DB_USERNAME=pilot DB_PASSWORD=local-only JWT_SECRET_BASE64=$(openssl rand -base64 32) CORS_ALLOWED_ORIGINS=https://api.example.org
export DB_URL="jdbc:postgresql://localhost:15443/postgres?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory" IMAGE_STORAGE_LOCAL_PATH="$ROOT/images"
export PGHOST=localhost PGPORT=15443 PGDATABASE=postgres PGUSER=pilot PGPASSWORD=local-only PGSSLMODE=verify-full PGSSLROOTCERT="$ROOT/cert.pem"
unset PGSERVICE PGSERVICEFILE
java -Xmx384m -XX:MaxMetaspaceSize=192m -Djavax.net.ssl.trustStore="$ROOT/trust.jks" -Djavax.net.ssl.trustStorePassword=localtest -jar backend/target/venuelookup-backend-0.0.1-SNAPSHOT.jar > "$ROOT/app.log" 2>&1 &
APP_PID=$!
for i in $(seq 1 120); do
  if curl --noproxy '*' -fsS http://127.0.0.1:18081/actuator/health 2>/dev/null | grep -q UP; then break; fi
  if ! kill -0 "$APP_PID" 2>/dev/null || [ "$i" = 120 ]; then tail -30 "$ROOT/app.log"; exit 1; fi
  sleep 1
done
psql -X -v ON_ERROR_STOP=1 -q <<'SQL'
DO $$
DECLARE u uuid := gen_random_uuid(); o uuid := gen_random_uuid(); i integer;
BEGIN
  INSERT INTO users(id,email,display_name,role) VALUES(u,'cache-owner@example.test','Synthetic owner','OWNER');
  INSERT INTO venue_owner_profiles(id,user_id,business_name) VALUES(o,u,'Synthetic cache fixtures');
  FOR i IN 0..31 LOOP
    INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,country_code,description,pricing_unit,price,capacity,indoor,status)
    VALUES(gen_random_uuid(),o,'Cache Fixture '||lpad(i::text,2,'0'),'Hall','Synthetic address','Austin','TX','US',
      CASE WHEN i=1 THEN 'Quiet room for strategic executive discussions and board meetings'
           ELSE 'Dance party celebration and formal wedding reception hall with music '||i::text END,
      'HOUR',100,CASE WHEN i=31 THEN 10 ELSE 80 END,true,CASE WHEN i=30 THEN 'PENDING' ELSE 'APPROVED' END);
  END LOOP;
END $$;
SQL
# 31 approved records including ineligible-by-capacity one; no pending record is cached.
"$EMBED_PYTHON" backend/ops/precompute_search_embeddings.py "$MODEL_DIR" --limit 50 --apply
test "$(psql -X -Atc 'SELECT count(*) FROM venue_search_embeddings')" = 31
"$EMBED_PYTHON" backend/ops/precompute_search_embeddings.py "$MODEL_DIR" --limit 50 > "$ROOT/dry.json"
python3 - "$ROOT/dry.json" <<'PY'
import json,sys
r=json.load(open(sys.argv[1]));assert r['already_current']==31 and r['prepared']==0 and r['written']==0
PY
curl --noproxy '*' -fsS 'http://127.0.0.1:18081/api/v1/venues/shortlist/candidates?city=Austin&state=TX&guestCount=20' > "$ROOT/results.json"
python3 - "$ROOT/results.json" <<'PY'
import json,sys
r=json.load(open(sys.argv[1]));assert len(r['candidates'])==30 and not r['truncated']
assert all(c['embedding'] is not None and len(c['embedding']['vector'])==512 for c in r['candidates'])
assert all(c['match']['name'] not in ['Cache Fixture 30','Cache Fixture 31'] for c in r['candidates'])
print('Actual endpoint returned 30 eligible vectors; pending and too-small excluded')
PY
if [ "${BROWSER_SMOKE:-0}" = 1 ]; then REAL_SMOKE_API=http://127.0.0.1:18081 node frontend-ops/smoke-semantic.cjs; fi
# Remove exact old text cache on edit, restore current embedding with explicit operation,
# then withdraw it. The rest remain cached.
psql -X -v ON_ERROR_STOP=1 -qc "UPDATE venues SET description='Changed public text' WHERE name='Cache Fixture 01'"
test "$(psql -X -Atc 'SELECT count(*) FROM venue_search_embeddings')" = 30
"$EMBED_PYTHON" backend/ops/precompute_search_embeddings.py "$MODEL_DIR" --limit 50 --apply
test "$(psql -X -Atc 'SELECT count(*) FROM venue_search_embeddings')" = 31
psql -X -v ON_ERROR_STOP=1 -qc "UPDATE venues SET status='PENDING' WHERE name='Cache Fixture 01'"
test "$(psql -X -Atc 'SELECT count(*) FROM venue_search_embeddings')" = 30
echo 'PASS: V17, actual TLS PostgreSQL cache, current-only batch, candidate API, invalidation and reindex'
