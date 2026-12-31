#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
test "${CODESPACES:-}" = true && test -n "${CODESPACE_NAME:-}" && test -n "${GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN:-}" || { echo "Run inside the approved private GitHub Codespace only."; exit 1; }
[[ "$CODESPACE_NAME" =~ ^[a-z0-9-]+$ && "$GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN" =~ ^[a-z0-9.-]+$ ]] || exit 1
umask 077
# New runtime; leave ~/.venuelookup-uat and its data intact.
ROOT="$HOME/.venuelookup-uat-us-v20"
mkdir -p "$ROOT" "$ROOT/images" "$ROOT/proxy"
exec 9>"$ROOT/start.lock"
flock -n 9 || { echo "Private UAT setup already running."; exit 1; }
CUSTOMER_ORIGIN="https://${CODESPACE_NAME}-8081.${GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN}"
OWNER_ORIGIN="https://${CODESPACE_NAME}-8082.${GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN}"
ADMIN_ORIGIN="https://${CODESPACE_NAME}-8083.${GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN}"
SHA="$(git rev-parse HEAD)"
git diff --quiet && git diff --cached --quiet || { echo "Refusing dirty UAT source."; exit 1; }
export ROOT CUSTOMER_ORIGIN OWNER_ORIGIN ADMIN_ORIGIN SHA
STATE="$ROOT/secrets"
if [ ! -s "$STATE" ]; then
  printf 'DB_PASSWORD=%s\nJWT_SECRET_BASE64=%s\nINITIAL_ADMIN_PASSWORD=%s\nOWNER_PASSWORD=%s\nCUSTOMER_PASSWORD=%s\nOTHER_PASSWORD=%s\n' "$(openssl rand -hex 24)" "$(openssl rand -base64 48)" "$(openssl rand -hex 16)" "$(openssl rand -hex 16)" "$(openssl rand -hex 16)" "$(openssl rand -hex 16)" > "$STATE"
fi
source "$STATE"
export DB_PASSWORD JWT_SECRET_BASE64 INITIAL_ADMIN_PASSWORD OWNER_PASSWORD CUSTOMER_PASSWORD OTHER_PASSWORD
PG_BIN="$(dirname "$(find /usr/lib/postgresql -path '*/bin/initdb' -type f | sort -V | tail -1)")"
if [ ! -s "$ROOT/db/PG_VERSION" ]; then
  printf '%s\n' "$DB_PASSWORD" > "$ROOT/db-pw"
  "$PG_BIN/initdb" -A scram-sha-256 --pwfile="$ROOT/db-pw" --encoding=UTF8 --no-locale -U uat -D "$ROOT/db"
  rm "$ROOT/db-pw"
fi
if [ ! -s "$ROOT/db/cert.pem" ]; then
  openssl req -x509 -nodes -newkey rsa:2048 -days 30 -subj '/CN=localhost' -addext 'subjectAltName=DNS:localhost,IP:127.0.0.1' -keyout "$ROOT/db/key.pem" -out "$ROOT/db/cert.pem"
  chmod 600 "$ROOT/db/key.pem"
fi
if [ ! -s "$ROOT/trust.jks" ]; then
 keytool -importcert -noprompt -alias uat -file "$ROOT/db/cert.pem" -keystore "$ROOT/trust.jks" -storepass teststore
fi
if ! "$PG_BIN/pg_ctl" -D "$ROOT/db" status >/dev/null 2>&1; then
 "$PG_BIN/pg_ctl" -D "$ROOT/db" -l "$ROOT/pg.log" -o "-c ssl=on -c ssl_cert_file=cert.pem -c ssl_key_file=key.pem -p 15442 -h 127.0.0.1 -c unix_socket_directories=" -w start 9>&-
fi
export PGHOST=localhost PGPORT=15442 PGUSER=uat PGDATABASE=postgres PGPASSWORD="$DB_PASSWORD" PGSSLMODE=verify-full PGSSLROOTCERT="$ROOT/db/cert.pem"
# Rebuild immutable exact branch if HEAD changed, never serve stale artifacts.
if [ "$(cat "$ROOT/revision" 2>/dev/null || true)" != "$SHA" ] || [ ! -s "$ROOT/app.jar" ] || [ ! -s "$ROOT/customer/index.html" ] || [ ! -s "$ROOT/owner/index.html" ] || [ ! -s "$ROOT/admin/index.html" ]; then
  if [ -s "$ROOT/proxy/nginx.pid" ]; then nginx -e stderr -p "$ROOT/proxy/" -c "$ROOT/nginx.conf" -s quit || true; fi
  if [ -s "$ROOT/api.pid" ]; then
    pid="$(cat "$ROOT/api.pid")"; if kill -0 "$pid" 2>/dev/null && tr '\0' ' ' < "/proc/$pid/cmdline" | grep -Fq "$ROOT/app.jar"; then kill "$pid"; for i in $(seq 1 25); do kill -0 "$pid" 2>/dev/null || break; sleep 1; done; fi
  fi
  (cd backend && MAVEN_OPTS='-Xmx384m -XX:ActiveProcessorCount=2' bash mvnw -B -DskipTests clean package)
  cp backend/target/venuelookup-backend-0.0.1-SNAPSHOT.jar "$ROOT/app.jar"
  npm ci
  if [ ! -s "$ROOT/model/model_quantized.onnx" ]; then bash frontend-ops/stage-semantic-assets.sh "$ROOT/model"; fi
  VITE_CODESPACE_TEST=1 VITE_PILOT_MODE=1 VITE_PUBLIC_BASE=/ VITE_ENQUIRY_API_ORIGIN="$CUSTOMER_ORIGIN" VITE_LOCAL_SEMANTIC=1 VENUE_SEMANTIC_ASSET_DIR="$ROOT/model" npm run build
  rm -rf "$ROOT/customer"; cp -a dist "$ROOT/customer"
  VITE_CODESPACE_TEST=1 VITE_OWNER_MODE=1 VITE_PUBLIC_BASE=/ VITE_ENQUIRY_API_ORIGIN="$OWNER_ORIGIN" npm run build
  rm -rf "$ROOT/owner"; cp -a dist-owner "$ROOT/owner"
  VITE_CODESPACE_TEST=1 VITE_OPERATOR_MODE=1 VITE_PUBLIC_BASE=/ VITE_ENQUIRY_API_ORIGIN="$ADMIN_ORIGIN" npm run build
  rm -rf "$ROOT/admin"; cp -a dist-operator "$ROOT/admin"
  printf '%s\n' "$SHA" > "$ROOT/revision"
fi
export SPRING_PROFILES_ACTIVE=pilot PORT=18081 SERVER_ADDRESS=127.0.0.1 IMAGE_STORAGE_PROVIDER=local
export DB_USERNAME=uat DB_URL='jdbc:postgresql://localhost:15442/postgres?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory'
export IMAGE_STORAGE_LOCAL_PATH="$ROOT/images" CORS_ALLOWED_ORIGINS="$CUSTOMER_ORIGIN,$OWNER_ORIGIN,$ADMIN_ORIGIN" INITIAL_ADMIN_EMAIL=qa-admin@example.test INITIAL_ADMIN_DISPLAY_NAME="Synthetic UAT Admin"
if ! curl -fsS http://127.0.0.1:18081/actuator/health >/dev/null 2>&1; then
 nohup java -Xmx384m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2 -Djavax.net.ssl.trustStore="$ROOT/trust.jks" -Djavax.net.ssl.trustStorePassword=teststore -jar "$ROOT/app.jar" > "$ROOT/api.log" 2>&1 < /dev/null 9>&- &
 echo $! > "$ROOT/api.pid"
fi
for i in $(seq 1 180); do
 if curl -fsS http://127.0.0.1:18081/actuator/health >/dev/null 2>&1; then break; fi
 if [ "$i" = 180 ]; then tail -35 "$ROOT/api.log"; exit 1; fi
 sleep 1
done
python3 .devcontainer/seed-uat.py
bash .devcontainer/cache-uat.sh
python3 .devcontainer/generate-uat.py
# Reuse authentic build CSP; role-specific edge routes are generated from constants.
python3 .devcontainer/generate-nginx.py
nginx -e stderr -p "$ROOT/proxy/" -c "$ROOT/nginx.conf" -t
if [ -s "$ROOT/proxy/nginx.pid" ] && kill -0 "$(cat "$ROOT/proxy/nginx.pid")" 2>/dev/null; then
 nginx -e stderr -p "$ROOT/proxy/" -c "$ROOT/nginx.conf" -s reload
else
 nginx -e stderr -p "$ROOT/proxy/" -c "$ROOT/nginx.conf" 9>&-
fi
for port in 8081 8082 8083; do curl -fsS "http://127.0.0.1:$port/health"; echo; done
echo "Private UAT guide: $CUSTOMER_ORIGIN/uat/ (keep ALL three ports Private and verify visibility in GitHub before sharing)"
