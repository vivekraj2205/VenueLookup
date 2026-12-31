"""Versioned synthetic private Codespace only; no real inventory or outreach."""
import os,json,pathlib,hashlib,secrets,subprocess,urllib.request,uuid
root=pathlib.Path(os.environ['ROOT']); flag=root/'fixtures.json'
if flag.exists(): raise SystemExit(0)
assert os.environ.get('CODESPACES')=='true' and root.name=='.venuelookup-uat-us-v20'
def sql(statement):
    return subprocess.check_output(['psql','-X','-v','ON_ERROR_STOP=1','-At','-c',statement],text=True).strip()
def q(s):return "'"+str(s).replace("'","''")+"'"
def ident(name):return str(uuid.uuid5(uuid.NAMESPACE_URL,'https://example.test/private-uat-v20/'+name))
def invite(email,role):
    code=secrets.token_hex(32)
    sql("INSERT INTO pilot_registration_invites(token_digest,email,role,expires_at) VALUES(%s,%s,%s,now()+interval '7 days')" % tuple(map(q,[hashlib.sha256(code.encode()).hexdigest(),email,role])))
    return code
def register(email,password,name,role,business=None):
    if sql('SELECT count(*) FROM users WHERE email='+q(email))=='1':return
    payload=dict(email=email,password=password,displayName=name,role=role,invitationCode=invite(email,role))
    if business:payload['businessName']=business
    req=urllib.request.Request('http://127.0.0.1:18081/api/v1/auth/register',json.dumps(payload).encode(),{'Content-Type':'application/json'})
    with urllib.request.urlopen(req,timeout=20) as response:assert response.status in (200,201)
owner='qa-owner@example.test'
register(owner,os.environ['OWNER_PASSWORD'],'Synthetic Owner','OWNER','UAT venues (synthetic)')
register('qa-customer@example.test',os.environ['CUSTOMER_PASSWORD'],'Synthetic Customer','CUSTOMER')
register('qa-other@example.test',os.environ['OTHER_PASSWORD'],'Synthetic Other Customer','CUSTOMER')
profile=sql("SELECT p.id FROM venue_owner_profiles p JOIN users u ON u.id=p.user_id WHERE u.email="+q(owner))
admin=sql("SELECT id FROM users WHERE email='qa-admin@example.test'")
assert uuid.UUID(profile) and uuid.UUID(admin)
fixtures=[
 ('UAT Executive Meeting Room','Quiet boardroom for strategy and executive discussion',80,65,'ALLOWED',None,'APPROVED',True,200000),
 ('UAT Banquet Hall','Elegant large celebration banquet room with dance floor',200,150,'ALLOWED',None,'APPROVED',True,250100),
 ('UAT Workshop Studio','Training classroom with projector and workshop tables',100,80,'ALLOWED','Synthetic condition: outside caterer must provide insurance','APPROVED',True,None),
 ('UAT Catering Prohibited Hall','Formal indoor hall with in-house catering only',100,90,'NOT_ALLOWED',None,'APPROVED',True,None),
 ('UAT Garden Terrace','Outdoor terrace with greenery and casual gathering',150,None,None,None,'APPROVED',False,None),
 ('UAT Unknown Layout Room','Flexible conference meeting room; layout not confirmed',100,None,None,None,'APPROVED',True,None),
 ('UAT Pending Listing','Pending record must never appear in public search',200,None,None,None,'PENDING',True,None),
 ('UAT Small Meeting Room','Tiny room for small meetings',10,8,'ALLOWED',None,'APPROVED',True,None)]
ids={}; statements=['BEGIN']
def add(s):statements.append(s.rstrip(';'))
for name,description,capacity,banquet,catering,conditions,status,indoor,floor in fixtures:
    i=ident(name);ids[name]=i
    add("INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,country_code,description,pricing_unit,price,capacity,indoor,status) VALUES("+','.join(map(q,[i,profile,name,'Synthetic venue','Fictional testing address','Austin','TX','US',description,'HOUR']))+f",100,{capacity},{str(indoor).lower()},"+q(status)+") ON CONFLICT(id) DO NOTHING")
    for event in ['Corporate Event','Workshop','Private Party']:
        add("INSERT INTO venue_event_types(venue_id,event_type) VALUES("+q(i)+","+q(event)+") ON CONFLICT DO NOTHING")
    for amenity in ['Parking','Wi-Fi','Air conditioning']:
        add("INSERT INTO venue_amenities(id,venue_id,amenity_name) VALUES("+q(ident(name+amenity))+","+q(i)+","+q(amenity)+") ON CONFLICT DO NOTHING")
    if banquet is not None or catering is not None:
        vals=[q(i),str(banquet) if banquet is not None else 'NULL',q('https://example.test/uat/capacity') if banquet is not None else 'NULL',q(catering) if catering else 'NULL',q('https://example.test/uat/catering') if catering else 'NULL',q(conditions) if conditions else 'NULL','CURRENT_DATE',q(admin)]
        add("INSERT INTO venue_fit_facts(venue_id,banquet_capacity,capacity_source_url,outside_catering_policy,catering_source_url,catering_conditions,reviewed_on,recorded_by) VALUES("+','.join(vals)+") ON CONFLICT DO NOTHING")
    if status=='APPROVED':
        v=ident(name+'verify')
        add("INSERT INTO enquiry_owner_verifications(id,venue_id,owner_profile_id,verified_by) VALUES("+','.join(map(q,[v,i,profile,admin]))+") ON CONFLICT DO NOTHING")
        if floor:
            add("INSERT INTO venue_usd_budget_floors(venue_id,verification_id,minimum_total_usd_cents,source_url,reviewed_on) VALUES("+','.join([q(i),q(v),str(floor),q('https://example.test/uat/budget'),'CURRENT_DATE'])+") ON CONFLICT DO NOTHING")
for city,state,count in [('Boulder','CO',90),('Denver','CO',91)]:
    for n in range(1,count+1):
        name='Synthetic Z Telescope Terrace' if city=='Boulder' and n==90 else f'Synthetic {city} Room {n:02d}'
        text='Astrophotography rooftop telescopes' if city=='Boulder' and n==90 else 'Vintage jazz saxophone performance' if city=='Denver' and n==75 else 'General event room'
        i=ident(name)
        add("INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,country_code,description,pricing_unit,price,capacity,indoor,status) VALUES("+','.join(map(q,[i,profile,name,'Event space','Synthetic address',city,state,'US',text,'HOUR']))+",100,60,true,'APPROVED') ON CONFLICT DO NOTHING")
        add("INSERT INTO venue_event_types(venue_id,event_type) VALUES("+q(i)+",'Workshop') ON CONFLICT DO NOTHING")
add('COMMIT');sql(';\n'.join(statements)+';')
new={'qa-new@example.test':invite('qa-new@example.test','CUSTOMER')}
temp=flag.with_suffix('.tmp');temp.write_text(json.dumps({'invites':new,'venues':ids}));temp.replace(flag)
print("Synthetic US fixtures seeded; no external notifications.")
