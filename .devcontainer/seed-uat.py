"""Only synthetic records in this disposable Codespace; no external requests."""
import os, json, pathlib, hashlib, secrets, subprocess, urllib.request, uuid
root=pathlib.Path(os.environ['ROOT'])
flag=root/'fixtures.json'
if flag.exists(): raise SystemExit(0)
def sql(statement):
    return subprocess.check_output(['psql','-X','-v','ON_ERROR_STOP=1','-At','-c',statement],text=True).strip()
def quote(s): return "'" + s.replace("'","''") + "'"
def invite(email,role):
    code=secrets.token_hex(32)
    sql("INSERT INTO pilot_registration_invites(token_digest,email,role,expires_at) VALUES(%s,%s,%s,now()+interval '7 days')" % tuple(map(quote,[hashlib.sha256(code.encode()).hexdigest(),email,role])))
    return code
def register(email,password,name,role,business=None):
    payload=dict(email=email,password=password,displayName=name,role=role,invitationCode=invite(email,role))
    if business: payload['businessName']=business
    req=urllib.request.Request('http://127.0.0.1:18080/api/v1/auth/register',json.dumps(payload).encode(),{'Content-Type':'application/json'})
    with urllib.request.urlopen(req,timeout=20) as response:
        assert response.status in (200,201)
owner='qa-owner@example.test'
register(owner,os.environ['OWNER_PASSWORD'],'Synthetic Owner','OWNER','UAT venues (synthetic)')
owner_profile=sql("SELECT p.id FROM venue_owner_profiles p JOIN users u ON u.id=p.user_id WHERE u.email="+quote(owner))
admin=sql("SELECT id FROM users WHERE email='qa-admin@example.test'")
assert uuid.UUID(owner_profile) and uuid.UUID(admin)
fixtures=[
 ('UAT Executive Meeting Room','Quiet boardroom for strategy and executive discussion',80,65,'ALLOWED',None,'APPROVED',True),
 ('UAT Banquet Hall','Elegant large celebration banquet room with dance floor',200,150,'ALLOWED',None,'APPROVED',True),
 ('UAT Workshop Studio','Training classroom with projector and workshop tables',100,80,'ALLOWED','Synthetic condition: outside caterer must provide insurance','APPROVED',True),
 ('UAT Catering Prohibited Hall','Formal indoor hall with in-house catering only',100,90,'NOT_ALLOWED',None,'APPROVED',True),
 ('UAT Garden Terrace','Outdoor terrace with greenery and casual gathering',150,None,None,None,'APPROVED',False),
 ('UAT Unknown Layout Room','Flexible conference meeting room; layout not confirmed',100,None,None,None,'APPROVED',True),
 ('UAT Pending Listing','Pending record must never appear in public search',200,None,None,None,'PENDING',True),
 ('UAT Small Meeting Room','Tiny room for small meetings',10,8,'ALLOWED',None,'APPROVED',True),
]
ids={}
for name,description,capacity,banquet,catering,conditions,status,indoor in fixtures:
    ident=str(uuid.uuid4());ids[name]=ident
    sql("INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,description,pricing_unit,price,capacity,indoor,status) VALUES("+','.join(map(quote,[ident,owner_profile,name,'Synthetic venue','Fictional testing address','Hyderabad','TG',description,'HOUR']))+f",100,{capacity},{str(indoor).lower()},"+quote(status)+")")
    for evt in ['Corporate Event','Workshop','Private Party']:
        sql("INSERT INTO venue_event_types(venue_id,event_type) VALUES("+quote(ident)+","+quote(evt)+")")
    for amenity in ['Parking','Wi-Fi','Air conditioning']:
        sql("INSERT INTO venue_amenities(id,venue_id,amenity_name) VALUES("+quote(str(uuid.uuid4()))+","+quote(ident)+","+quote(amenity)+")")
    if banquet is not None or catering is not None:
        # The provenance URLs are explicitly fictional test fixtures; not claims of real venue review.
        cap='NULL' if banquet is None else str(banquet)
        capsrc='NULL' if banquet is None else quote('https://example.test/uat/capacity')
        cat='NULL' if catering is None else quote(catering)
        catsrc='NULL' if catering is None else quote('https://example.test/uat/catering')
        cond='NULL' if conditions is None else quote(conditions)
        sql(f"INSERT INTO venue_fit_facts(venue_id,banquet_capacity,capacity_source_url,outside_catering_policy,catering_source_url,catering_conditions,reviewed_on,recorded_by) VALUES({quote(ident)},{cap},{capsrc},{cat},{catsrc},{cond},CURRENT_DATE,{quote(admin)})")
    if status=='APPROVED':
        sql("INSERT INTO enquiry_owner_verifications(id,venue_id,owner_profile_id,verified_by) VALUES("+','.join(map(quote,[str(uuid.uuid4()),ident,owner_profile,admin]))+")")
new={'qa-new@example.test':invite('qa-new@example.test','CUSTOMER'),'qa-other@example.test':invite('qa-other@example.test','CUSTOMER')}
flag.write_text(json.dumps({'invites':new,'venues':ids}))
print("Synthetic UAT records created. No external notifications.")
