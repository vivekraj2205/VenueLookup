#!/usr/bin/env python3
"""Bounded local-only smoke: no user data, no remote host or untrusted TLS."""
import argparse
import concurrent.futures
import http.client
import json
import ssl
import time

HOST = "localhost"
PORT = 18443
UPLOAD = "/api/v1/owner/venues/11111111-1111-1111-1111-111111111111/images"
SEARCH = "/api/v1/venues/shortlist?city=Hyderabad&guestCount=40"

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cert", required=True)
    args = parser.parse_args()
    ctx = ssl.create_default_context(cafile=args.cert)

    def request(method, path, body=None, headers=None):
        with_connection = http.client.HTTPSConnection(HOST, PORT, context=ctx, timeout=10)
        try:
            with_connection.request(method, path, body, headers or {},
                                    encode_chunked=(headers or {}).get("Transfer-Encoding") == "chunked")
            response = with_connection.getresponse()
            return response.status, dict((k.lower(), v) for k, v in response.getheaders()), response.read()
        finally:
            with_connection.close()

    def expect(method, path, status, body=None, headers=None):
        # Rate budget: normal checks spaced, separate from the intentional burst.
        time.sleep(.55)
        result = request(method, path, body, headers)
        assert result[0] == status, (method, path[:100], status, result[0], result[2][:250])
        return result

    assert b'"status":"UP"' in expect("GET", "/actuator/health", 200)[2]
    assert json.loads(expect("GET", SEARCH, 200)[2]) is not None
    expect("GET", "/actuator/env", 404)
    expect("GET", "/v3/api-docs", 404)
    expect("GET", "/actuator/health", 421, headers={"Host": "wrong.example.test"})
    expect("GET", "/api/v1/venues?x=" + "a"*4097, 414)
    expect("POST", "/api/v1/auth/login", 415, b"{}", {"Content-Encoding": "gzip"})
    expect("POST", "/api/v1/auth/login", 415, b"abc", {"Content-Type": "multipart/form-data; boundary=a"})
    expect("POST", "/api/v1/auth/login", 413, b"x"*65537)
    # Send too-large header only: no six-megabyte allocation or transfer.
    expect("POST", UPLOAD, 413, b"", {"Content-Length": str(6*1024*1024+1)})
    multipart = (b'--test\r\nContent-Disposition: form-data; name="file"; filename="synthetic.png"\r\n'
                 b'Content-Type: image/png\r\n\r\n' + b"x"*70000 + b"\r\n--test--\r\n")
    # An upload-sized payload may pass the edge, but not bypass API authentication.
    expect("POST", UPLOAD, 401, multipart, {"Content-Type":"multipart/form-data; boundary=test"})
    expect("POST", "/api/v1/auth/login", 411, iter([b"{}"]), {"Transfer-Encoding":"chunked"})
    expect("OPTIONS", UPLOAD, 413, b"x")
    cors = {"Origin":"https://localhost:5173", "Access-Control-Request-Method":"GET"}
    allowed = expect("OPTIONS", SEARCH, 200, headers=cors)
    assert allowed[1].get("access-control-allow-origin") == cors["Origin"]
    cors["Origin"] = "https://unknown.example.test"
    denied = expect("OPTIONS", SEARCH, 403, headers=cors)
    assert "access-control-allow-origin" not in denied[1]
    payload = json.dumps({"email":"qa-admin@example.test","password":"local-only-admin-123"})
    login = expect("POST", "/api/v1/auth/login", 200, payload, {"Content-Type":"application/json"})
    token = json.loads(login[2])["accessToken"]
    expect("GET", "/api/v1/admin/venues", 200, headers={"Authorization":"Bearer "+token})
    expect("GET", "/api/v1/admin/venues", 401)
    # Bounded 24-request burst over eight workers. A spoofed source IP must not
    # evade the transport-address and global limits. No load on public services.
    def probe(index):
        return request("GET", SEARCH, headers={"X-Forwarded-For": f"192.0.2.{index+1}", "Forwarded":f"for=192.0.2.{index+1}"})
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        responses = list(pool.map(probe, range(24)))
    codes = [r[0] for r in responses]
    assert set(codes) <= {200,429} and 200 in codes and 429 in codes, codes
    for status, headers, _ in responses:
        if status == 429:
            assert headers.get("retry-after") and headers.get("cache-control") == "no-store", headers
    time.sleep(6)
    assert request("GET", "/actuator/health")[0] == 200
    print(f"Bounded local burst: {codes.count(200)} accepted, {codes.count(429)} throttled; recovered.")
    # Auth-specific rate limit prevents a larger login burst even when general
    # traffic has refilled. No invalid user credentials are ever sent externally.
    statuses = []
    for _ in range(5):
        r = request("POST", "/api/v1/auth/login", b"{}", {"Content-Type":"application/json"})
        statuses.append(r[0])
        if r[0] == 429:
            assert r[1].get("retry-after")
    assert set(statuses) <= {400,429} and 400 in statuses and 429 in statuses, statuses
    print("TLS, routes, body/framing caps, CORS, login/role checks and auth-specific rate limits passed.")

if __name__ == "__main__":
    main()
