const assert=require('node:assert/strict'),fs=require('fs'),path=require('path'),https=require('https'),http=require('http'),crypto=require('crypto'),os=require('os'),{execFileSync}=require('child_process');
const {chromium}=require('playwright');
(async()=>{
  const api=process.env.REAL_SMOKE_API;
  if(!api||!/^http:\/\/127\.0\.0\.1:\d+$/.test(api))throw Error('Disposable loopback API required');
  const origin='https://127.0.0.1:18765',root=path.resolve(__dirname,'../dist'),temp=fs.mkdtempSync(path.join(os.tmpdir(),'venue-budget-tls-'));
  const header=fs.readFileSync(root+'/_headers','utf8').split('\n').find(s=>s.includes('Content-Security-Policy:')).split('Content-Security-Policy: ')[1];
  assert.match(header,/connect-src (?:'self' )?https:\/\/127\.0\.0\.1:18765;/);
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
    res.writeHead(200,{'Content-Type':{'.html':'text/html','.js':'text/javascript','.css':'text/css','.mjs':'text/javascript','.wasm':'application/wasm','.json':'application/json','.onnx':'application/octet-stream'}[path.extname(file)]||'application/octet-stream','Content-Security-Policy':header,'Cache-Control':'no-store','Referrer-Policy':'no-referrer','X-Frame-Options':'DENY'});fs.createReadStream(file).pipe(res)
  });
  await new Promise(r=>server.listen(18765,'127.0.0.1',r));
  let browser;
  try{
    browser=await chromium.launch({executablePath:process.env.CHROMIUM_EXECUTABLE||undefined,headless:true,args:['--no-sandbox','--ignore-certificate-errors-spki-list='+spki]});
    const ctx=await browser.newContext({viewport:{width:390,height:844}}),page=await ctx.newPage(),offsite=[],errors=[],writes=[],queries=[];
    page.setDefaultTimeout(60000);
    page.on('pageerror',e=>errors.push(e.message));
    page.on('request',r=>{
      if(r.method()==='PUT')writes.push(new URL(r.url()).pathname);
      const u=new URL(r.url());
      if(u.pathname.startsWith('/api/v1/venues/shortlist')){assert(!u.searchParams.has('description')&&!u.searchParams.has('q'));queries.push(u.searchParams);}
    });
    await ctx.route('**/*',r=>{if(new URL(r.request().url()).origin!==origin){offsite.push(r.request().url());return r.abort()}return r.continue()});
    await page.goto(origin);
    await page.getByRole('button',{name:'Browse venues',exact:true}).click();
    await page.locator('.venue-browse-card').first().waitFor();
    assert.equal(await page.locator('.venue-browse-card').count(),2);
    assert.equal(await page.getByText('Synthetic legacy unclassified Hall').count(),0);
    await page.getByRole('button',{name:'View Synthetic Restore Hall',exact:true}).click();
    await page.getByRole('region',{name:'Venue details'}).getByText('Synthetic restore fixture',{exact:true}).waitFor();
    await page.getByRole('button',{name:'Close venue details'}).click();

    const description=page.getByLabel('Describe your event (optional)');
    await description.fill('a business meeting event for all the investors around 15 members in florida, having amenities like snacks, pool, lunch, dinner, DJ, and some games');
    assert.equal(await page.getByLabel('US state').inputValue(),'FL');
    assert.equal(await page.getByLabel('City (optional)').inputValue(),'');
    assert.equal(await page.getByLabel('Shortlist guest count').inputValue(),'15');
    assert.equal(await page.getByLabel('Event type').inputValue(),'Corporate Event');
    assert.equal(await page.getByLabel('Shortlist layout').inputValue(),'UNSPECIFIED');
    assert.equal(await page.getByRole('checkbox',{name:'Pool',exact:true}).isChecked(),true);
    await page.getByText(/Confirm separately .*food or refreshments.*DJ or live music.*games or activities/).waitFor();
    await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
    await page.getByText('Showing 2 candidate venues for FL.',{exact:false}).waitFor();
    assert.equal(await page.getByText('Synthetic legacy unclassified Hall').count(),0);
    assert.equal(queries.at(-1).get('state'),'FL');assert.equal(queries.at(-1).get('city'),'');
    await page.getByRole('complementary',{name:'Ask the venue'}).getByText('food or refreshments',{exact:true}).waitFor();
    assert.equal(await page.getByLabel('Account password').count(),0);
    await page.locator('.catalogue-result').first().getByRole('button',{name:/View Synthetic/}).click();
    await page.getByRole('button',{name:'Prepare private enquiry',exact:true}).click();
    await page.getByLabel('Account password').waitFor();
    assert.deepEqual(writes,[]);
    await page.getByRole('button',{name:'Close account sign-in'}).click();
    // In the opt-in model build the AI proposes a real event label, but no API
    // is contacted until the customer accepts and submits the reviewed filters.
    if(await page.getByText('Optional local AI ranking',{exact:false}).count()){
      await description.fill('Our department needs a room for annual budget planning with directors in Miami, FL for 20 guests');
      await page.getByText('Optional local AI ranking',{exact:false}).click();
      const before=queries.length;
      await page.getByRole('button',{name:'Suggest event type with AI'}).click();
      await page.getByText('No clear AI suggestion.',{exact:false}).waitFor({timeout:60000});
      assert.equal(await page.getByLabel('Event type').inputValue(),'');
      assert.equal(queries.length,before);
      await description.fill('A place in Miami, FL for 20 guests to present an annual business roadmap to shareholders');
      await page.getByRole('button',{name:'Suggest event type with AI'}).click();
      await page.getByRole('button',{name:'Use Corporate Event',exact:true}).waitFor({timeout:60000});
      assert.equal(await page.getByLabel('Event type').inputValue(),'');
      assert.equal(queries.length,before);
      await page.getByRole('button',{name:'Use Corporate Event',exact:true}).click();
      await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
      await page.getByText('Local AI and keyword relevance',{exact:false}).waitFor({timeout:60000});
      assert.equal(queries.at(-1).get('event'),'Corporate Event');
      assert.equal(await page.locator('.catalogue-result').count(),2);
      await page.getByText('Optional local AI ranking',{exact:false}).click();
    }

    await description.fill('Event in Miami, FL for 20 guests under $499.99');
    assert.equal(await page.getByLabel('Maximum total budget (USD, optional)').inputValue(),'499.99');
    await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
    await page.getByText('No current reviewed USD minimum; budget fit is unknown.',{exact:true}).waitFor();
    assert.equal(await page.locator('.catalogue-result').count(),1);
    assert.equal(await page.locator('.catalogue-result h4').first().innerText(),'Synthetic Unknown Budget Hall');
    await page.getByLabel('Maximum total budget (USD, optional)').fill('500.00');
    await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
    await page.getByText('Reviewed minimum spend: $500.00 (lower bound only, not an all-in quote).',{exact:true}).waitFor();
    assert.equal(await page.locator('.catalogue-result').count(),2);
    assert.equal(await page.getByRole('link',{name:'Minimum spend source'}).getAttribute('href'),'https://example.test/synthetic-budget');
    assert.deepEqual(queries.slice(-2).map(q=>q.get('budgetUsdCents')),['49999','50000']);
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    assert.equal(await page.evaluate(()=>localStorage.length+sessionStorage.length),0);
    assert.deepEqual(writes,[]);
    // Fresh private customer journey, then signed-in selection and explicit replacement.
    const date=new Date();date.setUTCDate(date.getUTCDate()+30);
    const eventDate=date.toISOString().slice(0,10);
    await description.fill('Product launch in Miami, FL for 14 members on '+eventDate+'; lunch and dinner; 14 minutes of presentations; modern decor; discounts');
    assert.equal(await page.getByLabel('Event type').inputValue(),'Corporate Event');
    assert.equal(await page.getByLabel('Shortlist guest count').inputValue(),'14');
    await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
    await page.getByText('Showing 2 candidate venues for Miami, FL.',{exact:false}).waitFor();
    await page.locator('.catalogue-result').filter({hasText:'Synthetic Restore Hall'}).getByRole('button',{name:'View Synthetic Restore Hall'}).click();
    await page.getByRole('button',{name:'Prepare private enquiry'}).click();
    await page.getByLabel('Account email').fill('qa-fresh@example.test');
    await page.getByLabel('Account password').fill('local-only-admin-123');
    await page.getByRole('button',{name:'Sign in to account'}).click();
    await page.getByLabel('Account guest count').waitFor();
    assert.equal(await page.getByLabel('Account guest count').inputValue(),'14');
    await page.getByRole('region',{name:'My private enquiry'}).getByText('event duration',{exact:true}).waitFor();
    assert.equal(await page.getByLabel('Account event date').inputValue(),eventDate);
    assert.equal(queries.at(-1).has('eventDateHint'),false);
    await page.getByRole('checkbox',{name:'Save this private draft to my account'}).check();
    await page.getByRole('button',{name:'Save to account'}).click();
    await page.getByText('Account draft saved ·',{exact:false}).waitFor();
    await page.getByRole('button',{name:'Sign out of account'}).click();
    await page.getByRole('button',{name:'Sign in / My enquiry'}).click();
    await page.getByLabel('Account email').fill('qa-fresh@example.test');
    await page.getByLabel('Account password').fill('local-only-admin-123');
    await page.getByRole('button',{name:'Sign in to account'}).click();
    await page.getByText('Account draft saved ·',{exact:false}).waitFor();
    assert.equal(await page.getByText(/Synthetic Restore Hall.*14 guests/).count(),1);
    await page.locator('.catalogue-result').filter({hasText:'Synthetic Unknown Budget Hall'}).getByRole('button',{name:'View Synthetic Unknown Budget Hall'}).click();
    await page.getByRole('button',{name:'Prepare private enquiry'}).click();
    await page.getByRole('button',{name:'Review selected venue'}).click();
    assert.equal(await page.getByLabel('Catalogue venue').inputValue(),'dddddddd-dddd-dddd-dddd-dddddddddddd');
    assert.equal(writes.length,1,'selection must not write');
    await page.getByRole('button',{name:'Cancel edits'}).click();
    await page.getByText('Account draft saved ·',{exact:false}).waitFor();
    await page.getByRole('button',{name:'Delete account draft',exact:true}).click();
    await page.getByRole('button',{name:'Confirm delete from account'}).click();
    await page.getByLabel('Account guest count').waitFor();
    assert.deepEqual(errors,[]);assert.deepEqual(offsite,[]);assert.equal(writes.length,1);

    console.log('PASS: real HTTPS customer brief and US state scope, exact USD cents boundary, unknown price, no private query/offsite/browser storage');
  }finally{if(browser)await browser.close();server.close();fs.rmSync(temp,{recursive:true,force:true})}
})().catch(e=>{console.error(e);process.exit(1)});
