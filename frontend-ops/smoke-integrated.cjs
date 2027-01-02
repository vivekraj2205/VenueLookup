const assert=require('node:assert/strict'),fs=require('fs'),path=require('path'),https=require('https'),http=require('http'),crypto=require('crypto'),os=require('os'),{execFileSync}=require('child_process');
const {chromium}=require('playwright');
(async()=>{
 const api=process.env.REAL_SMOKE_API;if(!api||!/^http:\/\/127\.0\.0\.1:\d+$/.test(api))throw Error('Disposable loopback API required');
 const temp=fs.mkdtempSync(path.join(os.tmpdir(),'venue-integrated-'));
 execFileSync('openssl',['req','-x509','-nodes','-newkey','rsa:2048','-days','1','-subj','/CN=127.0.0.1','-addext','subjectAltName=IP:127.0.0.1','-keyout',temp+'/key.pem','-out',temp+'/cert.pem'],{stdio:'ignore'});
 const cert=fs.readFileSync(temp+'/cert.pem'),key=fs.readFileSync(temp+'/key.pem'),spki=crypto.createHash('sha256').update(new crypto.X509Certificate(cert).publicKey.export({type:'spki',format:'der'})).digest('base64');
 const servers=[],errors=[],offsite=[],report=[],queries=[];
 const mime={'.html':'text/html','.js':'text/javascript','.css':'text/css','.mjs':'text/javascript','.wasm':'application/wasm','.json':'application/json','.onnx':'application/octet-stream'};
 const origin=p=>'https://127.0.0.1:'+p;
 async function site(port,dir,role){
   const root=path.resolve(__dirname,'../'+dir),header=fs.readFileSync(root+'/_headers','utf8').split('\n').find(s=>s.includes('Content-Security-Policy:')).split('Content-Security-Policy: ')[1];
   const server=https.createServer({key,cert},(req,res)=>{
      const pathname=new URL(req.url,origin(port)).pathname;
      if(pathname.startsWith('/api/v1/')){
       // Separate private origins; only their role's endpoints, common auth and images.
       const allow=pathname.startsWith('/api/v1/auth/')||pathname.startsWith('/api/v1/images/')||
        (role==='customer'&&(pathname.startsWith('/api/v1/venues')||pathname.startsWith('/api/v1/enquiry-')))||
        (role==='owner'&&pathname.startsWith('/api/v1/owner/'))||
        (role==='admin'&&pathname.startsWith('/api/v1/admin/'));
       if(!allow){res.writeHead(403);return res.end()}
       const h={...req.headers,host:new URL(api).host};delete h.cookie;
       const upstream=http.request(api+req.url,{method:req.method,headers:h},r=>{res.writeHead(r.statusCode,{...r.headers,'cache-control':'no-store'});r.pipe(res)});upstream.on('error',()=>{res.writeHead(502);res.end()});req.pipe(upstream);return;
      }
      const file=path.resolve(root,'.'+(pathname==='/'?'/index.html':pathname));
      if(!file.startsWith(root+'/')||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);return res.end()}
      res.writeHead(200,{'Content-Type':mime[path.extname(file)]||'application/octet-stream','Content-Security-Policy':header,'Cache-Control':'no-store','Referrer-Policy':'no-referrer','X-Frame-Options':'DENY'});fs.createReadStream(file).pipe(res)
   });await new Promise(r=>server.listen(port,'127.0.0.1',r));servers.push(server);
 }
 let browser;
 try{
  await site(18765,'dist','customer');await site(18766,'dist-owner','owner');await site(18767,'dist-operator','admin');
  browser=await chromium.launch({executablePath:process.env.CHROMIUM_EXECUTABLE||undefined,headless:true,args:['--no-sandbox','--ignore-certificate-errors-spki-list='+spki]});
  async function open(port){
    const c=await browser.newContext({viewport:{width:390,height:844}}),p=await c.newPage();
    p.setDefaultTimeout(30000);p.on('pageerror',e=>errors.push(e.message));p.on('response',r=>{if(r.url().includes('/api/v1/')&&r.status()>=400)console.log('HTTP',port,r.request().method(),new URL(r.url()).pathname,r.status())});
    await c.route('**/*',r=>{if(new URL(r.request().url()).origin!==origin(port)){offsite.push(r.request().url());return r.abort()}return r.continue()});
    await p.goto(origin(port));return {p,c}
  }
  const {p:owner}=await open(18766),{p:admin}=await open(18767),{p:customer}=await open(18765);
  const login=async(p,email)=>{await p.bringToFront();await p.getByLabel('Email',{exact:true}).fill(email);await p.getByLabel('Password',{exact:true}).fill('local-only-admin-123');await p.getByRole('button',{name:'Sign in',exact:true}).click()};
  await login(owner,'qa-owner@example.test');try{await owner.getByText('Owner session active.',{exact:true}).waitFor()}catch(e){console.log('OWNER SCREEN',await owner.locator('body').innerText());throw e}
  await owner.getByRole('button',{name:'Add US venue'}).click();
  await owner.getByLabel('Venue name',{exact:true}).fill('Synthetic Connected Business Hall');
  await owner.getByLabel('Space type').fill('Meeting room');await owner.getByLabel('Street address').fill('42 Test Ave');await owner.getByLabel('City',{exact:true}).fill('Austin');await owner.getByLabel('US state').selectOption('TX');
  await owner.getByLabel('Description',{exact:true}).fill('Board meeting and product launch space for business presentations. Banquet layout.');
  await owner.getByLabel('General maximum capacity').fill('42');await owner.getByLabel('Owner claimed USD rate').fill('125.50');
  await owner.getByRole('checkbox',{name:'Corporate Event',exact:true}).check();await owner.getByRole('checkbox',{name:'Wi-Fi',exact:true}).check();
  await owner.getByRole('checkbox',{name:/These details are accurate/}).check();await owner.getByRole('button',{name:'Submit for review'}).click();await owner.getByText('Listing saved. Current moderation status refreshed.').waitFor();
  assert.equal(await owner.locator('dd').first().innerText(),'PENDING');
  // Customer must not see the pending room.
  const desc=customer.getByLabel('Describe your event (optional)');
  const button=customer.getByRole('button',{name:'Search catalogue',exact:true});
  async function search(q){
    await customer.bringToFront();await desc.fill(q);const started=performance.now();
    const resPromise=customer.waitForResponse(r=>r.url().includes('/api/v1/venues/shortlist/candidates')&&r.status()===200);
    await button.click();const res=await resPromise,body=await res.json();
    const u=new URL(res.url());assert(!u.searchParams.has('description')&&!u.searchParams.has('q')&&!u.searchParams.has('eventDateHint'));
    await customer.getByText(/Showing \d+ candidate venues|No approved venue matches/).waitFor();
    const rows=await customer.locator('.catalogue-result h4').allTextContents();
    const item={q,filters:Object.fromEntries(u.searchParams),pool:body.candidates.map(x=>x.match.name),truncated:body.truncated,cached:body.candidates.filter(x=>x.embedding).length,responseBytes:Buffer.byteLength(JSON.stringify(body)),rows,ms:Math.round(performance.now()-started)};
    report.push(item);queries.push(u);return item
  }
  const base='Board meeting in Austin, TX for 14 guests on 2027-02-14; under $2,500.; prefer parking.';
  let row=await search(base);assert(!row.pool.includes('Synthetic Connected Business Hall'));
  assert.equal(row.filters.budgetUsdCents,'250000');assert(!JSON.stringify(row.filters).includes('Parking'));
  assert(!row.pool.includes('Synthetic Austin Over Budget'));assert(row.pool.includes('Synthetic Austin Unknown Budget'));
  await customer.getByText('No current reviewed USD minimum; budget fit is unknown.',{exact:true}).waitFor();
  const uncertainGroup=customer.getByRole('region',{name:'Needs confirmation',exact:true});
  await uncertainGroup.getByRole('heading',{name:'Synthetic Austin Unknown Budget',exact:true}).waitFor();
  assert.equal(await customer.getByRole('region',{name:'No known mismatch for applied filters',exact:true}).getByRole('heading',{name:'Synthetic Austin Unknown Budget',exact:true}).count(),0);
  assert.equal(await customer.locator('.catalogue-result').filter({hasText:'Synthetic Austin Over Budget'}).count(),0);
  assert((await uncertainGroup.locator('.catalogue-result').count())<=2);
  await login(admin,'qa-admin@example.test');await admin.getByRole('button',{name:'Load pending listings'}).waitFor();
  await admin.getByRole('button',{name:'Load pending listings'}).click();await admin.getByRole('button',{name:'Synthetic Connected Business Hall | Austin | Pending'}).click();await admin.getByText('Pending listing inspected.').waitFor();
  await admin.getByRole('checkbox',{name:/I independently reviewed this exact pending listing/}).check();await admin.getByRole('button',{name:'Submit moderation decision'}).click();await admin.getByText('Listing approved.',{exact:false}).waitFor();
  await admin.getByRole('button',{name:'Load approved listings'}).click();
  // New listing created latest; approved queue sorts newest first.
  await admin.getByRole('button',{name:'Synthetic Connected Business Hall | Austin',exact:true}).click();await admin.getByRole('button',{name:'Inspect exact listing'}).click();await admin.getByText('Not independently verified; publishing is disabled').waitFor();
  await admin.getByRole('checkbox',{name:/I independently confirmed this exact room/}).check();await admin.getByRole('button',{name:'Verify exact owner recipient'}).click();await admin.getByText('Owner recipient verified.').waitFor();
  const today=new Date().toISOString().slice(0,10);
  await admin.getByLabel('Banquet capacity').fill('40');await admin.getByLabel('Capacity source (public HTTPS, no query)').fill('https://example.test/connected-capacity');await admin.getByLabel('Outside catering').selectOption('ALLOWED');await admin.getByLabel('Catering source (public HTTPS, no query)').fill('https://example.test/connected-catering');await admin.getByLabel('Source reviewed on').fill(today);
  await admin.getByRole('checkbox',{name:/I independently verified this exact room/}).check();await admin.getByRole('button',{name:'Save reviewed evidence'}).click();await admin.getByText('Reviewed evidence saved.').waitFor();
  await admin.getByLabel('Evidence category').selectOption('budget-floor');await admin.getByRole('button',{name:'Inspect exact listing'}).click();await admin.getByText('Current snapshot loaded.',{exact:false}).waitFor();
  await admin.getByLabel('Unconditional minimum USD').fill('2000');await admin.getByLabel('Budget source (public HTTPS, no query)').fill('https://example.test/connected-budget');await admin.getByLabel('Source reviewed on').fill(today);await admin.getByRole('checkbox',{name:/I independently verified this exact room/}).check();await admin.getByRole('button',{name:'Save reviewed evidence'}).click();await admin.getByText('Reviewed evidence saved.').waitFor();
  row=await search(base+'; no DJ; no discount needed; no meals needed');
  assert(row.pool.includes('Synthetic Connected Business Hall'));assert(!row.pool.includes('Synthetic Austin Over Budget'));assert(!row.filters.amenity);
  assert.equal(await customer.getByRole('complementary',{name:'Ask the venue'}).getByText('DJ or live music',{exact:true}).count(),0);
  // Contrast must be resolved before candidate selection, not merely soft ranking.
  const dinner=await search('Event in Austin, TX for 14 guests; family dinner rather than a wedding');
  assert(!dinner.filters.event);assert(dinner.pool.includes('Synthetic Connected Business Hall'));
  await customer.getByRole('complementary',{name:'Ask the venue'}).getByText('food or refreshments',{exact:true}).waitFor();
  const wedding=await search('Event in Austin, TX for 14 guests; wedding');
  assert.equal(wedding.filters.event,'Wedding');assert.equal(wedding.pool.length,0);
  const noCatering=await search('Event in Austin, TX for 14 guests; games instead of outside catering');
  assert.equal(noCatering.filters.outsideCateringRequired,'false');assert(noCatering.pool.includes('Synthetic Austin Over Budget'));
  const catering=await search('Event in Austin, TX for 14 guests; outside catering required rather than in-house catering');
  assert.equal(catering.filters.outsideCateringRequired,'true');assert(!catering.pool.includes('Synthetic Austin Over Budget'));
  assert(catering.pool.includes('Synthetic Connected Business Hall'));
  // An explicit total remains independent of a duration; exact reviewed
  // floor over the cap stays excluded, and the customer can choose a date.
  const duration=await search('Board meeting in Austin, TX for 14 guests; under $2,500; 2 hours');
  assert.equal(duration.filters.budgetUsdCents,'250000');
  assert(!duration.pool.includes('Synthetic Austin Over Budget'));
  await customer.getByRole('complementary',{name:'Ask the venue'}).getByText('event duration',{exact:true}).waitFor();
  const rejectedDate=new Date(Date.now()+60*86400000).toISOString().slice(0,10);
  const rejected=await search('Board meeting in Austin, TX for 14 guests; no event on '+rejectedDate+'; under $2,500; 2 hours');
  assert.equal(rejected.filters.budgetUsdCents,'250000');assert(!rejected.pool.includes('Synthetic Austin Over Budget'));
  await customer.getByText(/An exact event date was not selected/).waitFor();
  await customer.getByRole('complementary',{name:'Ask the venue'}).getByText('event date or date range',{exact:true}).waitFor();
  await customer.locator('.catalogue-result').filter({hasText:'Synthetic Connected Business Hall'}).getByRole('button',{name:'View Synthetic Connected Business Hall'}).click();
  await customer.getByRole('button',{name:'Prepare private enquiry'}).click();
  await customer.getByLabel('Account email').fill('qa-fresh@example.test');await customer.getByLabel('Account password').fill('local-only-admin-123');await customer.getByRole('button',{name:'Sign in to account'}).click();
  await customer.getByLabel('Account event date').waitFor();
  assert.equal(await customer.getByLabel('Account event date').inputValue(),'');
  assert.equal(await customer.getByLabel('Account event date').evaluate(e=>e.validity.valueMissing),true);
  assert.equal(await customer.getByRole('checkbox',{name:'event date or date range',exact:true}).isChecked(),true);
  rejected.draftDateInput='';rejected.confirmationNeeds=['event date or date range','event duration'];
  await customer.getByRole('button',{name:'Sign out of account'}).click();
  const coverage=await search('Event in Boulder, CO for 20 guests; astrophotography rooftop telescopes');
  assert.equal(coverage.pool.length,90);assert.equal(coverage.truncated,false);assert.equal(coverage.pool[89],'Synthetic Z Telescope Terrace');assert.equal(coverage.rows[0],'Synthetic Z Telescope Terrace');assert.equal(coverage.cached,90);
  await customer.getByText('Optional local AI ranking',{exact:false}).click();
  const coverageAi=await search('Event in Boulder, CO for 20 guests; stargazing and night sky photography rather than a general event room');
  await customer.getByText('Local AI and keyword relevance',{exact:false}).waitFor();
  assert.equal(coverageAi.pool.length,90);assert.equal(coverageAi.rows[0],'Synthetic Z Telescope Terrace');
  await customer.getByText('Reused 90 cached venue embeddings.',{exact:false}).waitFor();
  const overflow=await search('Event in Denver, CO for 20 guests; vintage jazz saxophone performance');
  assert.equal(overflow.pool.length,90);assert.equal(overflow.truncated,true);assert.equal(overflow.cached,0);assert.equal(overflow.rows[0],'Synthetic Denver Room 75');
  await customer.getByText(/AI unavailable; keyword relevance/).waitFor();await customer.getByText(/More eligible venues exist/).waitFor();
  await customer.getByText('Optional local AI ranking',{exact:false}).click();
  const zero=await search('Event in Austin, TX for 1000 guests');assert.equal(zero.pool.length,0);
  // Real optional model on same customer origin, compare ranked fit to expected.
  await customer.getByText('Optional local AI ranking',{exact:false}).click();
  const eventDate=new Date(Date.now()+30*86400000).toISOString().slice(0,10);
  const final=await search('Product launch in Austin, TX for fourteen guests on '+eventDate+'; banquet seating; outside catering; under $2,500.; modern decor; lunch; no DJ; games instead of a 2.5 hour projector session');
  await customer.getByText('Local AI and keyword relevance',{exact:false}).waitFor();
  assert.equal(final.filters.guestCount,'14');assert.equal(final.filters.layout,'BANQUET');assert.equal(final.filters.outsideCateringRequired,'true');assert.equal(final.rows[0],'Synthetic Connected Business Hall');
  await customer.locator('.catalogue-result').filter({hasText:'Synthetic Connected Business Hall'}).getByRole('button',{name:'View Synthetic Connected Business Hall'}).click();
  await customer.getByRole('button',{name:'Prepare private enquiry'}).click();
  await customer.getByLabel('Account email').fill('qa-fresh@example.test');await customer.getByLabel('Account password').fill('local-only-admin-123');await customer.getByRole('button',{name:'Sign in to account'}).click();await customer.getByLabel('Account guest count').waitFor();
  assert.equal(await customer.getByLabel('Account guest count').inputValue(),'14');assert.equal(await customer.getByLabel('Account event date').inputValue(),eventDate);
  await customer.getByRole('checkbox',{name:'decor or venue style',exact:true}).uncheck();
  assert.equal(await customer.getByRole('checkbox',{name:'games or activities',exact:true}).isChecked(),true);
  assert.equal(await customer.getByRole('checkbox',{name:'A/V equipment or projector',exact:true}).count(),0);
  assert.equal(await customer.getByRole('checkbox',{name:'event duration',exact:true}).count(),0);
  await customer.getByRole('checkbox',{name:'games or activities',exact:true}).uncheck();
  assert.equal(await customer.getByRole('checkbox',{name:'food or refreshments',exact:true}).isChecked(),true);
  await customer.getByRole('checkbox',{name:'Save this private draft to my account'}).check();await customer.getByRole('button',{name:'Save to account'}).click();await customer.getByText('Account draft saved ·',{exact:false}).waitFor();
  await customer.getByRole('complementary',{name:'Saved confirmation needs'}).getByText('food or refreshments',{exact:true}).waitFor();
  assert.equal(await customer.getByRole('complementary',{name:'Saved confirmation needs'}).getByText('decor or venue style',{exact:true}).count(),0);
  await customer.getByRole('checkbox',{name:/I agree to share this saved venue/}).check();await customer.getByRole('button',{name:'Queue internal review'}).click();await customer.getByText('Pending internal review ·',{exact:false}).waitFor();
  await admin.getByRole('button',{name:'Load pending enquiries'}).click();await admin.getByRole('button',{name:new RegExp(eventDate+' · 14 guests · BANQUET')}).click();await admin.getByText('Review current evidence and choose a disposition.').waitFor();
  assert.equal(await admin.getByText('food or refreshments',{exact:false}).count(),1);
  assert.equal(await admin.getByLabel('Enquiry disposition').locator('option[value="CHECKED"]').evaluate(option=>option.disabled),true);
  assert.equal(await admin.getByLabel('Enquiry disposition').inputValue(),'NEEDS_CONFIRMATION');
  await admin.getByRole('checkbox',{name:/I reviewed the event requirements/}).check();await admin.getByRole('button',{name:'Submit enquiry disposition'}).click();await admin.getByText('Review marked needs confirmation.').waitFor();
  await customer.getByRole('button',{name:'Refresh review status'}).click();await customer.getByText('More venue details need confirmation ·',{exact:false}).waitFor();
  assert.equal(await customer.getByRole('button',{name:'Check verified recipient'}).count(),0);
  await customer.getByRole('button',{name:'Withdraw review request'}).click();await customer.getByRole('button',{name:'Confirm withdrawal and erase review details'}).click();
  await customer.getByRole('button',{name:'Edit account draft'}).click();
  await customer.getByRole('checkbox',{name:'food or refreshments',exact:true}).uncheck();
  await customer.getByRole('checkbox',{name:'event date or date range',exact:true}).uncheck();
  await customer.getByRole('checkbox',{name:'Save this private draft to my account'}).check();await customer.getByRole('button',{name:'Save to account'}).click();await customer.getByText('Account draft saved ·',{exact:false}).waitFor();
  await customer.getByRole('checkbox',{name:/I agree to share this saved venue/}).check();await customer.getByRole('button',{name:'Queue internal review'}).click();await customer.getByText('Pending internal review ·',{exact:false}).waitFor();
  await admin.getByRole('button',{name:'Load pending enquiries'}).click();await admin.getByRole('button',{name:new RegExp(eventDate+' · 14 guests · BANQUET')}).click();await admin.getByText('Review current evidence and choose a disposition.').waitFor();
  await admin.getByLabel('Enquiry disposition').selectOption('CHECKED');await admin.getByRole('checkbox',{name:/I reviewed the event requirements/}).check();await admin.getByRole('button',{name:'Submit enquiry disposition'}).click();await admin.getByText('Review marked checked.').waitFor();
  await owner.getByRole('button',{name:'Reload listings'}).click();await owner.getByRole('button',{name:/Synthetic Connected Business Hall.*APPROVED/}).waitFor();await owner.getByRole('button',{name:'Load shared enquiries'}).click();await owner.getByText('No shared enquiries on this page.').waitFor();
  await customer.getByRole('button',{name:'Refresh review status'}).click();await customer.getByText('Published fit checked by the platform ·',{exact:false}).waitFor();
  await customer.getByRole('button',{name:'Check verified recipient'}).click();await customer.getByText(/Synthetic Connected Business Hall.*Not shared/).waitFor();
  await customer.getByRole('checkbox',{name:/I allow this verified venue-owner account/}).check();await customer.getByRole('button',{name:'Allow owner review'}).click();await customer.getByText('Owner access enabled',{exact:false}).waitFor();
  await owner.getByRole('button',{name:'Load shared enquiries'}).click();await owner.locator('.owner-lead').getByText('Synthetic Connected Business Hall',{exact:true}).waitFor();
  assert.equal(await owner.locator('.owner-lead').getByText(/qa-fresh@example.test|food or refreshments|decor or venue style/).count(),0);
  await customer.getByRole('button',{name:'Revoke owner access'}).click();await customer.getByText('Owner access revoked.',{exact:false}).waitFor();await owner.getByRole('button',{name:'Load shared enquiries'}).click();await owner.getByText('No shared enquiries on this page.').waitFor();
  // A fresh search without an accepted date must not fall back to the
  // existing saved draft's date, especially when that date was excluded.
  const mutations=[];
  const inspectWrite=r=>{if(/\/api\/v1\/enquiry-(?:draft|review)/.test(r.url())&&['POST','PUT','DELETE','PATCH'].includes(r.method()))mutations.push(r.method())};
  customer.on('request',inspectWrite);
  const existingRejected=await search('Board meeting in Austin, TX for 14 guests; no event on '+eventDate+'; under $2,500; 2 hours');
  assert.equal(existingRejected.filters.budgetUsdCents,'250000');
  await customer.locator('.catalogue-result').filter({hasText:'Synthetic Connected Business Hall'}).getByRole('button',{name:'View Synthetic Connected Business Hall'}).click();
  await customer.getByRole('button',{name:'Prepare private enquiry'}).click();
  await customer.getByRole('button',{name:'Review selected venue'}).click();
  await customer.getByLabel('Account event date').waitFor();
  assert.equal(await customer.getByLabel('Account event date').inputValue(),'');
  assert.equal(await customer.getByLabel('Account event date').evaluate(e=>e.validity.valueMissing),true);
  assert.equal(await customer.getByRole('checkbox',{name:'event date or date range',exact:true}).isChecked(),true);
  existingRejected.draftDateInput='';existingRejected.previousSavedDate=eventDate;existingRejected.mutations=mutations;
  customer.off('request',inspectWrite);assert.deepEqual(mutations,[]);
  // Negative API checks with a second synthetic customer; no raw user input is accepted.
  const request = async (route, method='GET', token, body) => {
    const response=await fetch(api+'/api/v1/'+route,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},...(body?{body:JSON.stringify(body)}:{})});
    return {status:response.status,body:response.status===204?null:await response.json()};
  };
  const t=(await request('auth/login','POST',null,{email:'qa-erase@example.test',password:'local-only-admin-123'})).body.accessToken;
  const oldDraft=(await request('enquiry-draft','GET',t)).body;
  const input={venueId:oldDraft.venueId,eventDate:oldDraft.eventDate,guestCount:oldDraft.guestCount,layout:oldDraft.layout,outsideCateringRequired:oldDraft.outsideCateringRequired,agreedToSave:true};
  for(const bad of [['raw private text'],['food or refreshments','food or refreshments'],[null],Array(9).fill('event duration')]) assert.equal((await request('enquiry-draft','PUT',t,{...input,confirmationNeeds:bad})).status,400);
  const saved=(await request('enquiry-draft','PUT',t,{...input,confirmationNeeds:['event duration','A/V equipment or projector']})).body;
  assert.deepEqual(saved.confirmationNeeds,['A/V equipment or projector','event duration']);
  const snapshot={requestKey:crypto.randomUUID(),draftReference:saved.reference,venueId:saved.venueId,eventDate:saved.eventDate,guestCount:saved.guestCount,layout:saved.layout,outsideCateringRequired:saved.outsideCateringRequired,confirmationNeeds:saved.confirmationNeeds,agreedToInternalReview:true};
  assert.equal((await request('enquiry-review','POST',t,{...snapshot,confirmationNeeds:[]})).status,409);
  assert.equal((await request('enquiry-review','POST',t,{...snapshot,agreedToInternalReview:false})).status,400);
  const queued=await request('enquiry-review','POST',t,snapshot);assert.equal(queued.status,200);
  assert.deepEqual((await request('enquiry-review','POST',t,{...snapshot,confirmationNeeds:[...snapshot.confirmationNeeds].reverse()})).body,queued.body);
  assert.equal((await request('enquiry-review','POST',t,{...snapshot,confirmationNeeds:[]})).status,409);
  assert.equal((await request('enquiry-draft','PUT',t,{...input,confirmationNeeds:[]})).status,200);
  assert.deepEqual((await request('enquiry-review','GET',t)).body.confirmationNeeds,snapshot.confirmationNeeds);
  assert.equal((await request('enquiry-review/'+queued.body.reference,'DELETE',t)).status,204);
  const tomb=await request('enquiry-review','POST',t,snapshot);assert.equal(tomb.body.status,'WITHDRAWN');assert.deepEqual(tomb.body.confirmationNeeds,[]);
  assert.equal((await request('enquiry-draft','DELETE',t)).status,204);
  for(const p of [owner,admin,customer]){assert.equal(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);assert.equal(await p.evaluate(()=>localStorage.length+sessionStorage.length),0)}
  // Isolate unavailable model in a fresh session: same SQL eligibility, lexical fallback.
  const {p:fallback,c:fallbackContext}=await open(18765);
  await fallbackContext.route('**/semantic-v1/**',r=>r.abort());
  await fallback.getByLabel('Describe your event (optional)').fill(base);await fallback.getByText('Optional local AI ranking',{exact:false}).click();await fallback.getByRole('button',{name:'Search catalogue',exact:true}).click();await fallback.getByText('AI unavailable; keyword relevance',{exact:false}).waitFor();
  assert.equal(await fallback.locator('.catalogue-result h4').filter({hasText:'Synthetic Austin Over Budget'}).count(),0);
  assert.deepEqual(errors,[]);assert.deepEqual(offsite,[]);
  console.log('INTEGRATED_SEARCH_REPORT '+JSON.stringify(report));
  console.log('PASS: customer/owner/admin across three HTTPS origins, same Spring Boot and TLS PostgreSQL; consent + revoke, scoped search, truncation, model and fallback');
 }finally{if(browser)await browser.close();await Promise.all(servers.map(s=>new Promise(r=>s.close(r))));fs.rmSync(temp,{recursive:true,force:true})}
})().catch(e=>{console.error(e);process.exitCode=1});
