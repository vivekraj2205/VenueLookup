const assert=require('node:assert/strict'),fs=require('fs'),path=require('path'),https=require('https'),http=require('http'),crypto=require('crypto'),os=require('os'),{execFileSync}=require('child_process');
const {chromium}=require('playwright');
(async()=>{
  const api=process.env.REAL_SMOKE_API;
  if(!api||!/^http:\/\/127\.0\.0\.1:\d+$/.test(api))throw Error('Disposable loopback API required');
  const origin='https://127.0.0.1:18765',root=path.resolve(__dirname,'../dist-operator'),temp=fs.mkdtempSync(path.join(os.tmpdir(),'venue-operator-tls-'));
  const header=fs.readFileSync(root+'/_headers','utf8').split('\n').find(s=>s.includes('Content-Security-Policy:')).split('Content-Security-Policy: ')[1];
  assert(header.includes("connect-src 'self';"));
  execFileSync('openssl',['req','-x509','-nodes','-newkey','rsa:2048','-days','1','-subj','/CN=127.0.0.1','-addext','subjectAltName=IP:127.0.0.1','-keyout',temp+'/key.pem','-out',temp+'/cert.pem'],{stdio:'ignore'});
  const cert=fs.readFileSync(temp+'/cert.pem'),spki=crypto.createHash('sha256').update(new crypto.X509Certificate(cert).publicKey.export({type:'spki',format:'der'})).digest('base64');
  const server=https.createServer({key:fs.readFileSync(temp+'/key.pem'),cert},(req,res)=>{
    if(req.url.startsWith('/api/v1/')){
      const h={...req.headers,host:new URL(api).host};delete h.cookie;
      const upstream=http.request(api+req.url,{method:req.method,headers:h},r=>{res.writeHead(r.statusCode,{...r.headers,'cache-control':'no-store'});r.pipe(res)});
      upstream.on('error',()=>{res.writeHead(502);res.end()});req.pipe(upstream);return;
    }
    const file=path.resolve(root,'.'+(req.url==='/'?'/index.html':req.url));
    if(!file.startsWith(root+'/')||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);return res.end()}
    res.writeHead(200,{'Content-Type':{'.html':'text/html','.js':'text/javascript','.css':'text/css'}[path.extname(file)]||'application/octet-stream','Content-Security-Policy':header,'Cache-Control':'no-store','Referrer-Policy':'no-referrer','X-Frame-Options':'DENY'});fs.createReadStream(file).pipe(res)
  });
  await new Promise(r=>server.listen(18765,'127.0.0.1',r));
  let browser;
  try{
    browser=await chromium.launch({executablePath:process.env.CHROMIUM_EXECUTABLE||undefined,headless:true,args:['--no-sandbox','--ignore-certificate-errors-spki-list='+spki]});
    const ctx=await browser.newContext({viewport:{width:390,height:844}}),page=await ctx.newPage(),offsite=[],errors=[],writes=[];
    page.setDefaultTimeout(30000);page.on('response',r=>{if(r.url().includes('/api/v1/')&&r.status()>=400)console.log('HTTP',r.request().method(),new URL(r.url()).pathname,r.status())});
    page.on('pageerror',e=>errors.push(e.message));
    page.on('request',r=>{if(r.method()==='PUT')writes.push(new URL(r.url()).pathname)});
    await ctx.route('**/*',r=>{if(new URL(r.request().url()).origin!==origin){offsite.push(r.request().url());return r.abort()}return r.continue()});

    const call=async(p,token,method='GET',data)=>{
      const response=await fetch(api+p,{method,headers:{...(token?{'Authorization':'Bearer '+token}:{}),...(data?{'Content-Type':'application/json'}:{})},body:data?JSON.stringify(data):undefined});
      return {status:response.status,body:response.status===204?null:await response.json()};
    };
    const login=async mail=>(await call('/api/v1/auth/login',null,'POST',{email:mail,password:'local-only-admin-123'})).body.accessToken;
    const doLogin=async mail=>{await page.getByLabel('Email',{exact:true}).fill(mail);await page.getByLabel('Password',{exact:true}).fill('local-only-admin-123');await page.getByRole('button',{name:'Sign in',exact:true}).click()};

    const payload={name:'Synthetic Admin Workshop',type:'Meeting room',address:'42 Test Ave',city:'Austin',state:'TX',country:'US',description:'Synthetic test listing',pricing:'HOUR',price:125.50,discount:0,capacity:30,indoor:true,eventTypes:['Workshop'],amenities:['Wi-Fi']};
    const customer=await login('qa-fresh@example.test'),owner=await login('qa-owner@example.test'),admin=await login('qa-admin@example.test');
    const created=await call('/api/v1/owner/venues',owner,'POST',payload);assert.equal(created.status,201);
    const id=created.body.venue.id,base='/api/v1/admin/venues/'+id;
    const f=new FormData();f.set('file',new Blob([Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aZ1sAAAAASUVORK5CYII=','base64')],{type:'image/png'}),'synthetic.png');f.set('altText','Synthetic admin image');
    const upload=await fetch(api+'/api/v1/owner/venues/'+id+'/images',{method:'POST',headers:{Authorization:'Bearer '+owner},body:f});assert.equal(upload.status,201);
    assert.equal((await call(base+'/moderation',customer)).status,403);assert.equal((await call(base+'/moderation',owner)).status,403);
    assert.equal((await call('/api/v1/admin/enquiry-reviews',owner)).status,403);
    await page.goto(origin);
    await doLogin('qa-owner@example.test');await page.getByText('Admin access rejected.',{exact:false}).waitFor();
    await doLogin('qa-admin@example.test');await page.getByRole('button',{name:'Load pending listings'}).waitFor();
    async function inspectPending(){await page.getByRole('button',{name:'Load pending listings'}).click();await page.getByRole('button',{name:'Synthetic Admin Workshop | Austin | Pending'}).click();await page.getByText('Pending listing inspected.').waitFor()}
    await inspectPending();
    await page.getByRole('button',{name:'Inspect image 1'}).click();
    const image=page.getByAltText('Selected listing upload for review');
    await image.waitFor();await page.waitForFunction(()=>document.querySelector('.operator-photo')?.naturalWidth===1);
    assert.equal(await page.getByRole('button',{name:'Submit moderation decision'}).isDisabled(),true);
    // Owner changes the same pending listing after admin inspection.
    assert.equal((await call('/api/v1/owner/venues/'+id,owner,'PUT',{...payload,capacity:42})).status,200);
    await page.getByRole('checkbox',{name:/I independently reviewed this exact pending listing/}).check();
    await page.getByRole('button',{name:'Submit moderation decision'}).click();
    await page.getByText('Listing or evidence changed.',{exact:false}).waitFor();
    assert.equal((await call('/api/v1/venues/'+id+'?country=US')).status,404);
    await inspectPending();
    await page.getByLabel('Moderation decision').selectOption('REJECT');
    await page.getByLabel('Rejection reason (visible to owner)').fill('Synthetic additional confirmation required');
    await page.getByRole('checkbox',{name:/I independently reviewed this exact pending listing/}).check();
    await page.getByRole('button',{name:'Submit moderation decision'}).click();await page.getByText('Listing rejected.',{exact:false}).waitFor();
    const mine=await call('/api/v1/owner/venues',owner);
    assert.equal(mine.body.find(x=>x.venue.id===id).rejectionReason,'Synthetic additional confirmation required');
    assert.equal((await call('/api/v1/owner/venues/'+id+'/resubmit',owner,'POST')).status,200);
    await inspectPending();await page.getByRole('checkbox',{name:/I independently reviewed this exact pending listing/}).check();await page.getByRole('button',{name:'Submit moderation decision'}).click();await page.getByText('Listing approved.',{exact:false}).waitFor();
    assert.equal((await call('/api/v1/venues/'+id+'?country=US')).status,200);
    await page.getByRole('button',{name:'Load approved listings'}).click();await page.getByRole('button',{name:'Synthetic Admin Workshop | Austin',exact:true}).click();await page.getByRole('button',{name:'Inspect exact listing'}).click();
    await page.getByText('Not independently verified; publishing is disabled').waitFor();
    assert.equal(await page.getByRole('button',{name:'Verify exact owner recipient'}).isDisabled(),true);
    const stale=(await call(base+'/fit-facts',admin)).body.listing;
    await page.getByRole('checkbox',{name:/I independently confirmed this exact room/}).check();
    await page.getByRole('button',{name:'Verify exact owner recipient'}).click();await page.getByText('Owner recipient verified.').waitFor();
    assert.equal((await call(base+'/fit-facts/recipient',admin,'PUT',{expectedListing:stale,independentlyReviewed:true,revoke:false})).status,409);
    const day=new Date().toISOString().slice(0,10);
    await page.getByLabel('Banquet capacity').fill('40');await page.getByLabel('Capacity source (public HTTPS, no query)').fill('https://example.test/capacity');
    await page.getByLabel('Outside catering').selectOption('ALLOWED');await page.getByLabel('Catering source (public HTTPS, no query)').fill('https://example.test/catering');
    await page.getByLabel('Source reviewed on').fill(day);
    await page.getByRole('checkbox',{name:/I independently verified this exact room/}).check();await page.getByRole('button',{name:'Save reviewed evidence'}).click();await page.getByText('Reviewed evidence saved.').waitFor();
    const date=new Date(Date.now()+30*86400000).toISOString().slice(0,10);
    const draft={venueId:id,eventDate:date,guestCount:20,agreedToSave:true,layout:'BANQUET',outsideCateringRequired:true};
    const d=await call('/api/v1/enquiry-draft',customer,'PUT',draft);assert.equal(d.status,200);
    const queued=await call('/api/v1/enquiry-review',customer,'POST',{requestKey:crypto.randomUUID(),draftReference:d.body.reference,venueId:id,eventDate:date,guestCount:20,layout:'BANQUET',outsideCateringRequired:true,agreedToInternalReview:true});assert.equal(queued.status,200);
    await page.getByRole('button',{name:'Load pending enquiries'}).click();await page.getByRole('button',{name:new RegExp(queued.body.reference)}).click();
    await page.getByText('Review current evidence and choose a disposition.').waitFor();
    await page.getByLabel('Enquiry disposition').selectOption('CHECKED');
    await page.getByRole('checkbox',{name:/I reviewed the event requirements/}).check();await page.getByRole('button',{name:'Submit enquiry disposition'}).click();await page.getByText('Review marked checked.').waitFor();
    const recipient=await call('/api/v1/enquiry-review/'+queued.body.reference+'/owner-sharing',customer);
    assert.equal(recipient.status,200);assert.equal(recipient.body.sharedAt,null);
    // Admin disposition alone cannot expose the request; customer must explicitly consent.
    assert.equal((await call('/api/v1/owner/enquiry-reviews',owner)).body.some(x=>x.reference===queued.body.reference),false);
    assert.equal((await call('/api/v1/enquiry-review/'+queued.body.reference+'/owner-sharing',customer,'PUT',{verificationId:recipient.body.verificationId,agreedToOwnerReview:true})).status,200);
    const leads=(await call('/api/v1/owner/enquiry-reviews',owner)).body;assert(leads.some(x=>x.reference===queued.body.reference));assert(!JSON.stringify(leads).includes('qa-fresh@example.test'));
    await page.getByRole('button',{name:'Inspect exact listing'}).click();await page.getByText('Current snapshot loaded.',{exact:false}).waitFor();
    await page.getByRole('checkbox',{name:/I intend to revoke this exact verified recipient/}).check();
    await page.getByRole('button',{name:'Revoke recipient verification'}).click();await page.getByText('Recipient verification revoked.').waitFor();
    assert.equal((await call('/api/v1/owner/enquiry-reviews',owner)).body.some(x=>x.reference===queued.body.reference),false);
    // Independent unclear request must not be classified checked.
    const c2=await login('qa-erase@example.test');const d2=await call('/api/v1/enquiry-draft',c2,'PUT',{...draft,venueId:'dddddddd-dddd-dddd-dddd-dddddddddddd',layout:'UNSPECIFIED',outsideCateringRequired:false});assert.equal(d2.status,200);
    const q2=await call('/api/v1/enquiry-review',c2,'POST',{requestKey:crypto.randomUUID(),draftReference:d2.body.reference,venueId:d2.body.venueId,eventDate:date,guestCount:20,layout:'UNSPECIFIED',outsideCateringRequired:false,agreedToInternalReview:true});assert.equal(q2.status,200);
    await page.getByRole('button',{name:'Load pending enquiries'}).click();await page.getByRole('button',{name:new RegExp(q2.body.reference)}).click();await page.getByText('Review current evidence and choose a disposition.').waitFor();
    assert.equal(await page.locator('option[value="CHECKED"]').evaluate(e=>e.disabled),true);
    assert.equal((await call('/api/v1/admin/enquiry-reviews/'+q2.body.reference+'/decision',admin,'POST',{outcome:'CHECKED'})).status,409);
    await page.getByRole('checkbox',{name:/I reviewed the event requirements/}).check();await page.getByRole('button',{name:'Submit enquiry disposition'}).click();await page.getByText('Review marked needs confirmation.').waitFor();
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    assert.equal(await page.evaluate(()=>localStorage.length+sessionStorage.length),0);
    await page.getByRole('button',{name:'Sign out',exact:true}).click();await page.getByRole('heading',{name:'Admin sign in'}).waitFor();
    assert.deepEqual(offsite,[]);assert.deepEqual(errors,[]);
    console.log('PASS: real admin HTTPS browser; stale moderation blocked, photo, reject/resubmit/approve, verified recipient, source facts, checked/needs confirmation, explicit share/revoke; no storage/offsite');
  }finally{if(browser)await browser.close();server.close();fs.rmSync(temp,{recursive:true,force:true})}
})().catch(e=>{console.error(e);process.exit(1)})
