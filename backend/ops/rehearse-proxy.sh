#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
# Local synthetic only. Requires a Java 21 runtime including keytool,
# PostgreSQL binaries, nginx, openssl, curl and python3. No real DB or secrets.
: "${PG_BIN:?Set PG_BIN to PostgreSQL server bin directory}"
: "${NGINX_BIN:=nginx}"
test -s backend/target/venuelookup-backend-0.0.1-SNAPSHOT.jar
ROOT=$(mktemp -d /tmp/venue-proxy-qa.XXXXXX)
chmod 700 "$ROOT"
APP_PID=
PROXY_PID=
cleanup(){
    if [ -n "$PROXY_PID" ]; then kill "$PROXY_PID" 2>/dev/null || true; wait "$PROXY_PID" 2>/dev/null || true; fi
    if [ -n "$APP_PID" ]; then kill "$APP_PID" 2>/dev/null || true; wait "$APP_PID" 2>/dev/null || true; fi
    "$PG_BIN/pg_ctl" -D "$ROOT/db" -m immediate -w stop >/dev/null 2>&1 || true
    rm -rf "$ROOT"
}
trap cleanup EXIT
# Check ports before starting; never contact pre-existing services.
python3 - <<'PY'
import socket
for port in (8080, 15441, 18443):
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", port))
PY
mkdir -m 700 "$ROOT/images" "$ROOT/client-body" "$ROOT/proxy-body"
openssl req -x509 -nodes -newkey rsa:2048 -days 1 -subj '/CN=localhost' -addext 'subjectAltName=DNS:localhost,IP:127.0.0.1' -keyout "$ROOT/key.pem" -out "$ROOT/cert.pem" >/dev/null 2>&1
"$PG_BIN/initdb" -A trust --encoding=UTF8 --no-locale -U pilot -D "$ROOT/db" >/dev/null
cp "$ROOT/cert.pem" "$ROOT/db/cert.pem"; cp "$ROOT/key.pem" "$ROOT/db/key.pem"; chmod 600 "$ROOT/db/key.pem"
"$PG_BIN/pg_ctl" -D "$ROOT/db" -l "$ROOT/postgres.log" -o "-c ssl=on -c ssl_cert_file=cert.pem -c ssl_key_file=key.pem -p 15441 -h 127.0.0.1 -c unix_socket_directories=''" -w start
keytool -importcert -noprompt -alias local -file "$ROOT/cert.pem" -keystore "$ROOT/trust.jks" -storepass localtest >/dev/null
export SPRING_PROFILES_ACTIVE=pilot PORT=8080 SERVER_ADDRESS=127.0.0.1 IMAGE_STORAGE_PROVIDER=local DB_USERNAME=pilot DB_PASSWORD=local-only JWT_SECRET_BASE64=$(openssl rand -base64 32) INITIAL_ADMIN_EMAIL=qa-admin@example.test INITIAL_ADMIN_PASSWORD=local-only-admin-123 CORS_ALLOWED_ORIGINS=https://localhost:5173
export DB_URL="jdbc:postgresql://localhost:15441/postgres?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory" IMAGE_STORAGE_LOCAL_PATH="$ROOT/images"
START_SECONDS=$SECONDS
java -Xmx384m -XX:MaxMetaspaceSize=192m -Djavax.net.ssl.trustStore="$ROOT/trust.jks" -Djavax.net.ssl.trustStorePassword=localtest -jar backend/target/venuelookup-backend-0.0.1-SNAPSHOT.jar > "$ROOT/app.log" 2>&1 &
APP_PID=$!
for i in $(seq 1 90); do
    if curl --noproxy '*' -fsS http://127.0.0.1:8080/actuator/health 2>/dev/null | grep -q UP; then break; fi
    if ! kill -0 "$APP_PID" 2>/dev/null || [ "$i" = 90 ]; then tail -40 "$ROOT/app.log"; exit 1; fi
    sleep 1
done
printf "Local app startup: %s seconds; RSS KiB: %s\n" "$((SECONDS-START_SECONDS))" "$(ps -o rss= -p "$APP_PID" | tr -d ' ')"
sed -e 's|@@LISTEN@@|127.0.0.1:18443|g' -e 's|@@HOST@@|localhost|g' -e "s|@@CERT@@|$ROOT/cert.pem|g" -e "s|@@KEY@@|$ROOT/key.pem|g" backend/ops/pilot-nginx.conf > "$ROOT/nginx.conf"
"$NGINX_BIN" -e stderr -p "$ROOT/" -c "$ROOT/nginx.conf" -t
"$NGINX_BIN" -e stderr -p "$ROOT/" -c "$ROOT/nginx.conf" -g 'daemon off;' > "$ROOT/nginx.log" 2>&1 &
PROXY_PID=$!
sleep 1
kill -0 "$PROXY_PID"
python3 backend/ops/proxy_smoke.py --cert "$ROOT/cert.pem"
printf "Local app post-burst RSS KiB: %s\n" "$(ps -o rss= -p "$APP_PID" | tr -d ' ')"
printf 'Synthetic nginx -> packaged Spring Boot -> TLS PostgreSQL rehearsal passed.\n'
