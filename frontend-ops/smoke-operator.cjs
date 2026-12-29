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
    page.setDefaultTimeout(60000);
    page.on('pageerror',e=>errors.push(e.message));
    page.on('request',r=>{if(r.method()==='PUT')writes.push(new URL(r.url()).pathname)});
    await ctx.route('**/*',r=>{if(new URL(r.request().url()).origin!==origin){offsite.push(r.request().url());return r.abort()}return r.continue()});
    const id='dddddddd-dddd-dddd-dddd-dddddddddddd',base='/api/v1/admin/venues/'+id;
    const call=async(p,token,method='GET',data)=>{
      const response=await fetch(api+p,{method,headers:{...(token?{'Authorization':'Bearer '+token}:{}),...(data?{'Content-Type':'application/json'}:{})},body:data?JSON.stringify(data):undefined});
      return {status:response.status,body:response.status===204?null:await response.json()};
    };
    const login=async mail=>(await call('/api/v1/auth/login',null,'POST',{email:mail,password:'local-only-admin-123'})).body.accessToken;
    const doLogin=async mail=>{await page.getByLabel('Email',{exact:true}).fill(mail);await page.getByLabel('Password',{exact:true}).fill('local-only-admin-123');await page.getByRole('button',{name:'Sign in',exact:true}).click()};
    await page.goto(origin);await page.getByRole('heading',{name:'Catalogue evidence'}).waitFor();
    await doLogin('qa-customer@example.test');await page.getByText('Admin access rejected.',{exact:false}).waitFor();
    await doLogin('qa-owner@example.test');await page.getByText('Admin access rejected.',{exact:false}).waitFor();
    const customer=await login('qa-customer@example.test'),owner=await login('qa-owner@example.test');
    assert.equal((await call(base+'/fit-facts',customer)).status,403);assert.equal((await call(base+'/budget-floor',owner)).status,403);
    await doLogin('qa-admin@example.test');await page.getByRole('button',{name:'Load approved listings'}).waitFor();
    await page.getByRole('button',{name:'Load approved listings'}).click();
    await page.getByRole('button',{name:'Synthetic Unknown Budget Hall | Miami'}).click();
    await page.getByRole('button',{name:'Inspect exact listing'}).click();
    await page.getByText('Not independently verified; publishing is disabled').waitFor();
    assert.equal(await page.getByRole('button',{name:'Save reviewed evidence'}).isEnabled(),false);
    const admin=await login('qa-admin@example.test');
    assert.equal((await call(base+'/enquiry-owner-verification',admin,'PUT',{expectedOwnerProfileId:'44444444-4444-4444-4444-444444444444',independentlyVerified:true})).status,204);
    await page.getByRole('button',{name:'Inspect exact listing'}).click();await page.getByText('Current snapshot loaded.',{exact:false}).waitFor();
    const day=new Date().toISOString().slice(0,10);
    const confirm=()=>page.getByRole('checkbox',{name:/I independently verified/}).check();
    await page.getByLabel('Banquet capacity').fill('60');await page.getByLabel('Capacity source (public HTTPS, no query)').fill('https://example.test/room');await page.getByLabel('Source reviewed on').fill(day);
    assert.equal(await page.getByRole('button',{name:'Save reviewed evidence'}).isEnabled(),false);
    await confirm();await page.getByRole('button',{name:'Save reviewed evidence'}).click();await page.getByText('Reviewed evidence saved.',{exact:true}).waitFor();
    const f=(await call(base+'/fit-facts',admin)).body;assert.equal(f.facts.banquetCapacity,60);
    assert.equal((await call(base+'/fit-facts',admin,'PUT',{expectedListing:f.listing,expectedRevision:f.revision,independentlyReviewed:true,withdraw:false,facts:{...f.facts,banquetCapacity:65}})).status,200);
    await page.getByLabel('Banquet capacity').fill('70');await confirm();await page.getByRole('button',{name:'Save reviewed evidence'}).click();
    await page.getByText('Listing or evidence changed.',{exact:false}).waitFor();assert.equal(await page.getByRole('button',{name:'Save reviewed evidence'}).count(),0);
    assert.equal((await call(base+'/fit-facts',admin)).body.facts.banquetCapacity,65);
    await page.getByRole('button',{name:'Inspect exact listing'}).click();await page.getByText('Current snapshot loaded.',{exact:false}).waitFor();
    await page.getByRole('checkbox',{name:'Withdraw this exact published evidence'}).check();await page.getByRole('checkbox',{name:/I independently reviewed/}).check();await page.getByRole('button',{name:'Withdraw evidence'}).click();await page.getByText('Evidence withdrawn.',{exact:true}).waitFor();
    assert.equal((await call(base+'/fit-facts',admin)).body.facts,null);
    await page.getByLabel('Evidence category').selectOption('budget-floor');await page.getByRole('button',{name:'Inspect exact listing'}).click();await page.getByText('Current snapshot loaded.',{exact:false}).waitFor();
    await page.getByLabel('Unconditional minimum USD').fill('600.00');await page.getByLabel('Budget source (public HTTPS, no query)').fill('https://example.test/budget');await page.getByLabel('Source reviewed on').fill(day);await confirm();
    await page.getByRole('button',{name:'Save reviewed evidence'}).click();await page.getByText('Reviewed evidence saved.',{exact:true}).waitFor();
    assert.equal((await call(base+'/budget-floor',admin)).body.floor.minimumTotalUsdCents,60000);
    const search='/api/v1/venues/shortlist?city=Miami&state=FL&guestCount=20&layout=UNSPECIFIED&outsideCateringRequired=false&budgetUsdCents=';
    assert(!(await call(search+'59999')).body.some(r=>r.venueId===id));assert((await call(search+'60000')).body.some(r=>r.venueId===id));
    await page.getByRole('checkbox',{name:'Withdraw this exact published evidence'}).check();await page.getByRole('checkbox',{name:/I independently reviewed/}).check();await page.getByRole('button',{name:'Withdraw evidence'}).click();await page.getByText('Evidence withdrawn.',{exact:true}).waitFor();
    assert.equal((await call(base+'/budget-floor',admin)).body.floor,null);
    assert.equal((await call(base+'/enquiry-owner-verification',admin,'DELETE')).status,204);
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    assert.equal(await page.evaluate(()=>localStorage.length+sessionStorage.length),0);
    await page.getByRole('button',{name:'Sign out',exact:true}).click();await page.getByRole('heading',{name:'Admin sign in'}).waitFor();assert.equal(await page.getByText('Synthetic Unknown Budget Hall',{exact:false}).count(),0);
    assert.equal(writes.length,5);assert.deepEqual(offsite,[]);assert.deepEqual(errors,[]);
    console.log('PASS: real HTTPS operator browser, customer/owner denied, approved listing, recipient gate, fit publish/stale conflict/withdraw, budget boundary and withdraw, signout, no storage or offsite network');
  }finally{if(browser)await browser.close();server.close();fs.rmSync(temp,{recursive:true,force:true})}
})().catch(e=>{console.error(e);process.exit(1)})
