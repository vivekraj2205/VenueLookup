import os,pathlib
root=pathlib.Path(os.environ['ROOT'])
roles=[('customer',8081,os.environ['CUSTOMER_ORIGIN'],r'auth/|images/|venues(?:/|$)|enquiry-draft(?:/|$)|enquiry-review(?:/|$)'),('owner',8082,os.environ['OWNER_ORIGIN'],r'auth/|images/|owner/'),('admin',8083,os.environ['ADMIN_ORIGIN'],r'auth/|images/|admin/')]
common=f'''worker_processes 1;
pid {root}/proxy/nginx.pid;
error_log {root}/proxy/error.log warn;
events {{ worker_connections 128; }}
http {{
 include /etc/nginx/mime.types;
 default_type application/octet-stream;
 access_log off;
 client_body_temp_path {root}/proxy/client-body;
 proxy_temp_path {root}/proxy/proxy-body;
 scgi_temp_path {root}/proxy/scgi;
 uwsgi_temp_path {root}/proxy/uwsgi;
 fastcgi_temp_path {root}/proxy/fastcgi;
 client_max_body_size 6m;
 client_body_timeout 15s;
 proxy_read_timeout 30s;
 proxy_connect_timeout 5s;
 proxy_buffering on;
 map_hash_bucket_size 128;
 # GitHub's private tunnel rewrites browser Origin and Host to localhost.
 # Only an exact per-port same-origin triple is normalized; arbitrary or
 # cross-site origins stay unchanged and cannot authorize a write.
 map "$http_origin|$http_host|$http_sec_fetch_site" $uat_origin {{
  default $http_origin;
'''
for _,port,origin,_ in roles:
    common+=f'  "http://localhost:{port}|localhost:{port}|same-origin" "{origin}";\n'
common+=' }\n'

for role,port,origin,pattern in roles:
    headers=(root/role/'_headers').read_text()
    csp=next(x.strip().split(': ',1)[1] for x in headers.splitlines() if 'Content-Security-Policy:' in x)
    guide=f'location /uat/ {{ alias {root}/guide/; index index.html; }}' if role=='customer' else ''
    common+=f'''
 server {{
  listen 0.0.0.0:{port};
  root {root}/{role};
  add_header Content-Security-Policy "{csp}" always;
  add_header X-Content-Type-Options nosniff always;
  add_header Referrer-Policy no-referrer always;
  add_header X-Frame-Options DENY always;
  add_header Cache-Control "no-store" always;
  add_header Permissions-Policy "camera=(), microphone=(), geolocation=()" always;
  add_header X-Robots-Tag "noindex, nofollow" always;
  location = /health {{ proxy_pass http://127.0.0.1:18081/actuator/health; proxy_set_header Cookie ""; }}
  location ~ ^/api/v1/(?:{pattern}) {{
   # Browser writes originate only from the matching GitHub HTTPS origin.
   # Safe methods may lack Origin; backend still verifies bearer roles.
   set $bad "";
   if ($request_method !~ ^(GET|HEAD|OPTIONS)$) {{ set $bad "write"; }}
   if ($uat_origin = "{origin}") {{ set $bad ""; }}
   if ($bad = "write") {{ return 403; }}
   proxy_pass http://127.0.0.1:18081;
   proxy_http_version 1.1;
   proxy_set_header Cookie "";
   proxy_set_header Origin $uat_origin;
   proxy_hide_header Set-Cookie;
   proxy_set_header X-Forwarded-For "";
   proxy_set_header X-Forwarded-Host "";
   proxy_set_header X-Forwarded-Proto "";
   proxy_set_header X-Real-IP "";
   proxy_set_header Forwarded "";
   proxy_set_header Connection "";
  }}
  location /api/ {{ return 403; }}
  location ~ ^/semantic-v1/.*\\.mjs$ {{ default_type application/javascript; try_files $uri =404; }}
  {guide}
  location / {{ try_files $uri $uri/ /index.html; }}
 }}
'''
(root/'nginx.conf').write_text(common+'}\n')
