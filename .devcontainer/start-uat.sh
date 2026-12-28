#!/usr/bin/env bash
# Test-only environment; changes never touch production or the user's other projects.
set -euo pipefail
cd "$(dirname "$0")/.."
test "${CODESPACES:-}" = true && test -n "${CODESPACE_NAME:-}" && test -n "${GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN:-}" || { echo "Run inside the private GitHub Codespace only."; exit 1; }
umask 077
ROOT="$HOME/.venuelookup-uat"
mkdir -p "$ROOT" "$ROOT/images" "$ROOT/proxy"
ORIGIN="https://${CODESPACE_NAME}-8080.${GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN}"
STATE="$ROOT/secrets"
if [ ! -s "$STATE" ]; then
  printf 'DB_PASSWORD=%s\nJWT_SECRET_BASE64=%s\nINITIAL_ADMIN_PASSWORD=%s\nOWNER_PASSWORD=%s\n' "$(openssl rand -hex 24)" "$(openssl rand -base64 48)" "$(openssl rand -hex 16)" "$(openssl rand -hex 16)" > "$STATE"
fi
source "$STATE"
export DB_PASSWORD JWT_SECRET_BASE64 INITIAL_ADMIN_PASSWORD OWNER_PASSWORD
export ROOT ORIGIN
if curl -fsS http://127.0.0.1:8080/health >/dev/null 2>&1; then echo "Private test running at $ORIGIN"; exit 0; fi
PG_BIN="$(dirname "$(find /usr/lib/postgresql -path "*/bin/initdb" -type f | sort -V | tail -1)")"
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
  "$PG_BIN/pg_ctl" -D "$ROOT/db" -l "$ROOT/pg.log" -o "-c ssl=on -c ssl_cert_file=cert.pem -c ssl_key_file=key.pem -p 15441 -h 127.0.0.1 -c unix_socket_directories=" -w start
fi
export PGHOST=localhost PGPORT=15441 PGUSER=uat PGDATABASE=postgres PGPASSWORD="$DB_PASSWORD"
if [ ! -s backend/target/venuelookup-backend-0.0.1-SNAPSHOT.jar ]; then
  (cd backend && bash mvnw -B -DskipTests package)
fi
export SPRING_PROFILES_ACTIVE=pilot PORT=18080 SERVER_ADDRESS=127.0.0.1 IMAGE_STORAGE_PROVIDER=local
export DB_USERNAME=uat DB_URL='jdbc:postgresql://localhost:15441/postgres?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory'
export IMAGE_STORAGE_LOCAL_PATH="$ROOT/images" CORS_ALLOWED_ORIGINS="$ORIGIN" INITIAL_ADMIN_EMAIL=qa-admin@example.test INITIAL_ADMIN_DISPLAY_NAME="Synthetic UAT Admin"
if ! curl -fsS http://127.0.0.1:18080/actuator/health >/dev/null 2>&1; then
  nohup java -Xmx384m -XX:MaxMetaspaceSize=192m -Djavax.net.ssl.trustStore="$ROOT/trust.jks" -Djavax.net.ssl.trustStorePassword=teststore -jar backend/target/venuelookup-backend-0.0.1-SNAPSHOT.jar > "$ROOT/api.log" 2>&1 < /dev/null &
fi
for i in $(seq 1 120); do
  if curl -fsS http://127.0.0.1:18080/actuator/health >/dev/null 2>&1; then break; fi
  if [ "$i" = 120 ]; then tail -50 "$ROOT/api.log"; exit 1; fi
  sleep 1
done
python3 .devcontainer/seed-uat.py
if [ ! -s dist/semantic-v1/model_quantized.onnx ]; then
  npm ci
  if [ ! -s "$ROOT/model/model_quantized.onnx" ]; then bash frontend-ops/stage-semantic-assets.sh "$ROOT/model"; fi
  VITE_PILOT_MODE=1 VITE_PUBLIC_BASE=/ VITE_ENQUIRY_API_ORIGIN="$ORIGIN" VITE_LOCAL_SEMANTIC=1 VENUE_SEMANTIC_ASSET_DIR="$ROOT/model" npm run build
fi
python3 .devcontainer/generate-uat.py
# Only the GitHub-authenticated private forwarded port is visible; no database/API port forwarding.
# The API keeps pilot body/rate/auth controls. Nginx listens HTTP inside the private Codespace, GitHub terminates HTTPS.
sed -e "s|@@ROOT@@|$ROOT|g" -e "s|@@DIST@@|$PWD/dist|g" -e "s|@@ORIGIN@@|$ORIGIN|g" .devcontainer/uat-nginx.conf > "$ROOT/nginx.conf"
nginx -e stderr -p "$ROOT/proxy/" -c "$ROOT/nginx.conf" -t
nginx -e stderr -p "$ROOT/proxy/" -c "$ROOT/nginx.conf"
curl -fsS http://127.0.0.1:8080/health
echo
echo "Private UAT ready: $ORIGIN (sign in to GitHub; keep port visibility PRIVATE). Test guide: $ORIGIN/uat/"
