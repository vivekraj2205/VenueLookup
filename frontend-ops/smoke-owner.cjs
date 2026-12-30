const assert=require('node:assert/strict'),fs=require('fs'),path=require('path'),https=require('https'),http=require('http'),crypto=require('crypto'),os=require('os'),{execFileSync}=require('child_process');
const {chromium}=require('playwright');
(async()=>{
  const api=process.env.REAL_SMOKE_API;
  if(!api||!/^http:\/\/127\.0\.0\.1:\d+$/.test(api))throw Error('Disposable loopback API required');
  const origin='https://127.0.0.1:18765',root=path.resolve(__dirname,'../dist-owner'),temp=fs.mkdtempSync(path.join(os.tmpdir(),'venue-budget-tls-'));
  const header=fs.readFileSync(root+'/_headers','utf8').split('\n').find(s=>s.includes('Content-Security-Policy:')).split('Content-Security-Policy: ')[1];
  assert.match(header,/connect-src 'self';/);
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
    const ctx=await browser.newContext({viewport:{width:390,height:844}}),page=await ctx.newPage(),offsite=[],errors=[];
    page.setDefaultTimeout(60000);
    page.on('pageerror',e=>errors.push(e.message));
    await ctx.route('**/*',r=>{if(new URL(r.request().url()).origin!==origin){offsite.push(r.request().url());return r.abort()}return r.continue()});
    page.on('response', r=>{if(r.url().includes('/api/v1/')&&r.status()>=400)console.log('Expected or failed HTTP',r.request().method(),new URL(r.url()).pathname,r.status())});
    async function auth(email){
      const r=await fetch(api+'/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({email,password:'local-only-admin-123'})});
      assert.equal(r.status,200);return (await r.json()).accessToken;
    }
    async function request(token,path,method='GET',body){
      return fetch(api+'/api/v1'+path,{method,headers:{Authorization:'Bearer '+token,...(body?{'Content-Type':'application/json'}:{})},body:body?JSON.stringify(body):undefined});
    }
    await page.goto(origin);
    const login=async email=>{
      await page.getByLabel('Email',{exact:true}).fill(email);
      await page.getByLabel('Password',{exact:true}).fill('local-only-admin-123');
      await page.getByRole('button',{name:'Sign in',exact:true}).click();
    };
    await login('qa-customer@example.test');
    await page.getByText('Owner access rejected.',{exact:false}).waitFor();
    await login('qa-owner@example.test');
    await page.getByText('Owner session active.',{exact:true}).waitFor();
    await page.getByRole('button',{name:'Load shared enquiries'}).click();
    await page.getByText('Date:',{exact:false}).waitFor();
    assert.equal(await page.locator('.owner-lead').count(),1);
    assert.equal(await page.getByText(/qa-customer@example.test|11111111-1111-1111-1111-111111111111/).count(),0);
    await page.getByRole('button',{name:'Add US venue'}).click();
    await page.getByLabel('Venue name',{exact:true}).fill('Synthetic Owner Workshop');
    await page.getByLabel('Space type').fill('Meeting room');
    await page.getByLabel('Street address').fill('Test address 42');
    await page.getByLabel('City',{exact:true}).fill('Austin');
    await page.getByLabel('US state').selectOption('TX');
    await page.getByLabel('Description',{exact:true}).fill('Synthetic test listing');
    await page.getByLabel('General maximum capacity').fill('30');
    await page.getByLabel('Owner claimed USD rate').fill('125.50');
    await page.getByRole('checkbox',{name:'Workshop',exact:true}).check();
    await page.getByRole('checkbox',{name:'Wi-Fi',exact:true}).check();
    assert.equal(await page.getByRole('button',{name:'Submit for review'}).isDisabled(),true);
    await page.getByRole('checkbox',{name:/These details are accurate/}).check();
    await page.getByRole('button',{name:'Submit for review'}).click();
    await page.getByText('Listing saved. Current moderation status refreshed.').waitFor();
    assert.equal(await page.locator('dd').first().innerText(),'PENDING');
    await page.getByRole('button',{name:'Edit listing'}).click();
    await page.getByLabel('General maximum capacity').fill('42');
    await page.getByRole('checkbox',{name:/These details are accurate/}).check();
    await page.getByRole('button',{name:'Save changes'}).click();
    await page.getByText('Listing saved. Current moderation status refreshed.').waitFor();
    assert.equal(await page.locator('dd').nth(2).innerText(),'42');
    // Real multipart server processing of a small synthetic PNG.
    await page.getByLabel('Image file').setInputFiles({name:'synthetic.png',mimeType:'image/png',buffer:Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aZ1sAAAAASUVORK5CYII=','base64')});
    await page.getByLabel('Image description').fill('Synthetic owner image');
    await page.getByRole('checkbox',{name:/permission to publish this image/}).check();
    await page.getByRole('button',{name:'Upload image'}).click();
    await page.getByText('Image uploaded. Current moderation status refreshed.').waitFor();
    await page.getByText('Synthetic owner image',{exact:true}).waitFor();
    const admin=await auth('qa-admin@example.test'),other=await auth('qa-other-owner@example.test');
    const list=await request(admin,'/admin/venues?status=PENDING');
    assert.equal(list.status,200);
    const created=(await list.json()).content.find(x=>x.venue.name==='Synthetic Owner Workshop').venue.id;
    const forbidden=await request(other,'/owner/venues/'+created+'/resubmit','POST');
    assert([403,404].includes(forbidden.status),'another owner must not modify listing');
    const rejected=await request(admin,'/admin/venues/'+created+'/reject','POST',{reason:'Synthetic review requires confirmation'});
    assert.equal(rejected.status,200);
    await page.getByRole('button',{name:'Reload listings'}).click();
    await page.getByRole('button',{name:/Synthetic Owner Workshop.*REJECTED/}).click();
    await page.getByText('Review reason: Synthetic review requires confirmation').waitFor();
    page.once('dialog',d=>d.accept());
    await page.getByRole('button',{name:'Resubmit for review'}).click();
    await page.getByText('Resubmitted for review.').waitFor();
    assert.equal(await page.locator('dd').first().innerText(),'PENDING');
    const approved=await request(admin,'/admin/venues/'+created+'/approve','POST');
    assert.equal(approved.status,200);
    assert.equal((await fetch(api+'/api/v1/venues/'+created+'?country=US')).status,200);
    await page.getByRole('button',{name:'Reload listings'}).click();
    await page.getByRole('button',{name:/Synthetic Owner Workshop.*APPROVED/}).click();
    await page.getByRole('button',{name:'Edit listing'}).click();
    await page.getByLabel('General maximum capacity').fill('43');
    await page.getByRole('checkbox',{name:/These details are accurate/}).check();
    await page.getByRole('button',{name:'Save changes'}).click();
    await page.getByText('Listing saved. Current moderation status refreshed.').waitFor();
    assert.equal(await page.locator('dd').first().innerText(),'PENDING');
    assert.equal((await fetch(api+'/api/v1/venues/'+created+'?country=US')).status,404);
    const customer=await auth('qa-customer@example.test');
    const revoke=await request(customer,'/enquiry-review/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa/owner-sharing','DELETE');
    assert.equal(revoke.status,204);
    await page.getByRole('button',{name:'Load shared enquiries'}).click();
    await page.getByText('No shared enquiries on this page.').waitFor();
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    assert.equal(await page.evaluate(()=>localStorage.length+sessionStorage.length),0);
    await page.getByRole('button',{name:'Sign out'}).click();
    await login('qa-other-owner@example.test');
    await page.getByText('Owner session active.',{exact:true}).waitFor();
    assert.equal(await page.getByText(/Synthetic Owner Workshop|Synthetic Restore Hall/).count(),0);
    await page.getByRole('button',{name:'Load shared enquiries'}).click();
    await page.getByText('No shared enquiries on this page.').waitFor();
    await page.getByRole('button',{name:'Sign out'}).click();
    await login('qa-admin@example.test');
    await page.getByText('Owner access rejected.',{exact:false}).waitFor();
    assert.deepEqual(offsite,[]);
    assert.deepEqual(errors,[]);
    console.log('Private owner browser: role isolation, consented leads, US listing submit/edit, image upload, mobile, no offsite or storage passed');
  }finally{if(browser)await browser.close();await new Promise(r=>server.close(r));fs.rmSync(temp,{recursive:true,force:true})}
})().catch(e=>{console.error(e);process.exitCode=1});
