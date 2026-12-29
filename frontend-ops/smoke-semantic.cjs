const fs=require('fs'),path=require('path'), https=require('https'), os=require('os'), execFileSync=require('child_process').execFileSync, assert=require('node:assert/strict');
const {chromium}=require('playwright');
(async()=>{
 const root=path.resolve(__dirname,'../dist');
 const realApi=process.env.REAL_SMOKE_API;
 if(realApi && !/^http:\/\/127\.0\.0\.1:\d+$/.test(realApi))throw Error('Real smoke API must be a disposable loopback listener');
 const expectedTop=realApi?'Cache Fixture 01':'Fixture 1';
 const header=fs.readFileSync(root+'/_headers','utf8').split('\n').find(s=>s.includes('Content-Security-Policy:')).split('Content-Security-Policy: ')[1];
 const origin='https://127.0.0.1:18765';
 const tmp=fs.mkdtempSync(path.join(os.tmpdir(),'venue-semantic-tls-'));
 execFileSync('openssl',['req','-x509','-nodes','-newkey','rsa:2048','-days','1','-subj','/CN=127.0.0.1','-addext','subjectAltName=IP:127.0.0.1','-keyout',tmp+'/key','-out',tmp+'/cert'],{stdio:'ignore'});
 const received=new Map(), errors=[], offsite=[], queries=[];
 let failModel=false, cacheMode='normal';
 const manifest=JSON.parse(fs.readFileSync(path.resolve(__dirname,'semantic-assets.json'),'utf8'));
 const immutable=new Set([...Object.keys(manifest),'semantic-worker-v3.mjs'].map(n=>'/semantic-v1/'+n));
 const builtHeaders=fs.readFileSync(root+'/_headers','utf8');
 const cachePaths=[...builtHeaders.matchAll(/^([^\s]+)\n  Cache-Control: public, max-age=31536000, immutable$/gm)].map(m=>m[1]);
 assert.deepEqual(new Set(cachePaths),immutable,'only exact pinned static paths may be cached');
 const server=https.createServer({key:fs.readFileSync(tmp+'/key'),cert:fs.readFileSync(tmp+'/cert')},async(req,res)=>{
   try {
    const url=new URL(req.url,origin);
    received.set(url.pathname,(received.get(url.pathname)||0)+1);
    if(url.pathname.includes('/shortlist')){
      assert(!url.searchParams.has('description')&&!url.searchParams.has('q'));queries.push(url.searchParams);
      let payload;
      if(realApi){
        const response=await fetch(realApi+url.pathname+url.search);
        payload=await response.json();assert.equal(response.status,200);
        if(url.pathname.endsWith('/candidates')){
          assert.equal(payload.candidates.length,30);
          if(cacheMode==='none')for(const c of payload.candidates)c.embedding=null;
          if(cacheMode==='stale')payload.candidates[0].embedding.textSha256='0'.repeat(64);
        }
      } else {
        const descriptions=['Dance reception and loud music','Quiet room for strategic executive meetings','Party dance floor and cocktails','Conference space for lectures','Banquet wedding hall','Boardroom with strategy discussion'];
        const candidates=descriptions.map((relevanceText,i)=>({relevanceText,match:{venueId:'00000000-0000-4000-8000-'+String(i).padStart(12,'0'),name:'Fixture '+i,city:'Austin',state:'TX',country:'US',generalCapacity:80,facts:null,needsConfirmation:i===5,matchedEvent:url.searchParams.get('event')}}));
        payload=url.pathname.endsWith('/candidates')?{candidates,truncated:false}:candidates.slice(0,5).map(x=>x.match);
      }
      res.writeHead(200,{'Content-Type':'application/json','Cache-Control':'no-store'});return res.end(JSON.stringify(payload));
    }
    if(failModel && url.pathname.endsWith('model_quantized.onnx')){res.writeHead(503,{'Cache-Control':'no-store'});return res.end()}
    const file=path.resolve(root,'.'+(url.pathname==='/'?'/index.html':url.pathname));
    if(!file.startsWith(root+'/')||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);return res.end()}
    const mime={'.html':'text/html','.js':'text/javascript','.mjs':'text/javascript','.css':'text/css','.wasm':'application/wasm','.json':'application/json','.onnx':'application/octet-stream'}[path.extname(file)]||'application/octet-stream';
    res.writeHead(200,{'Content-Length':fs.statSync(file).size,'Content-Type':mime,'Content-Security-Policy':header,'X-Content-Type-Options':'nosniff','Cache-Control':immutable.has(url.pathname)?'public, max-age=31536000, immutable':'no-store'});
    fs.createReadStream(file).pipe(res);
   } catch(e){errors.push(String(e));res.writeHead(500);res.end()}
 }); await new Promise(r=>server.listen(18765,'127.0.0.1',r));
 const {createHash,X509Certificate}=require('crypto');
 const spki=createHash('sha256').update(new X509Certificate(fs.readFileSync(tmp+'/cert')).publicKey.export({type:'spki',format:'der'})).digest('base64');
 // Isolated ordinary profile (not incognito's smaller in-memory cache); trust only this disposable certificate.
 const options={executablePath:process.env.CHROMIUM_EXECUTABLE || undefined,args:['--no-sandbox','--disk-cache-size=268435456','--ignore-certificate-errors-spki-list='+spki],headless:true,viewport:{width:390,height:844}};
 const ctx=await chromium.launchPersistentContext(tmp+'/profile',options);
 let fresh;
 try {
  const page=await ctx.newPage();
  const workers=[];
  function observe(p) {
    p.on('pageerror',e=>errors.push(e.message));
    p.on('worker',w=>workers.push(w));
    p.on('request',r=>{if(new URL(r.url()).origin!==origin) offsite.push(r.url())});
  }
  observe(page);
  await page.goto(origin+'/');
  await page.getByLabel('Describe your event (optional)').fill('Quiet room in Austin, TX for 20 people to discuss strategy with executives');
  await page.getByRole('button',{name:'Reset filters from description'}).click();
  await page.getByText('Optional local AI ranking',{exact:false}).click();
  if(!realApi){
    // Real model performs intent classification BEFORE any API search.
    await page.getByLabel('Describe your event (optional)').fill('Our department needs a room for annual budget planning with directors in Austin, TX for 20 guests');
    const intentStart=Date.now();
    await page.getByRole('button',{name:'Suggest event type with AI'}).click();
    await page.getByRole('button',{name:'Use Corporate Event',exact:true}).waitFor({timeout:60000});
    console.log('AI intent cold ms',Date.now()-intentStart);
    assert.equal(await page.getByLabel('Event type').inputValue(),'');
    assert.equal(queries.length,0,'model suggestion must not initiate SQL search');
    await page.getByRole('button',{name:'Dismiss',exact:true}).click();
    assert.equal(await page.getByLabel('Event type').inputValue(),'');
    const warmIntent=Date.now();
    await page.getByRole('button',{name:'Suggest event type with AI'}).click();
    await page.getByRole('button',{name:'Use Corporate Event',exact:true}).click({timeout:60000});
    console.log('AI intent warm ms',Date.now()-warmIntent);
    assert.equal(await page.getByLabel('Event type').inputValue(),'Corporate Event');
    await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
    await page.getByText('Local AI and keyword relevance',{exact:false}).waitFor({timeout:60000});
    assert.equal(queries.at(-1).get('event'),'Corporate Event');
    await page.getByLabel('Describe your event (optional)').fill('Board meeting in Austin, TX for 15 guests; a pool is required and parking is optional; projector and snacks');
    assert.equal(await page.getByLabel('Event type').inputValue(),'Corporate Event');
    assert.equal(await page.getByRole('checkbox',{name:'Pool',exact:true}).isChecked(),true);
    assert.equal(await page.getByRole('checkbox',{name:'Parking',exact:true}).isChecked(),false);
    assert.equal(await page.getByRole('button',{name:'Suggest event type with AI'}).count(),0);
    await page.getByLabel('Describe your event (optional)').fill('Quiet room in Austin, TX for 20 people to discuss strategy with executives');
  }
  const started=Date.now();
  await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
  await page.getByText('Local AI and keyword relevance',{exact:false}).waitFor({timeout:60000});
  console.log('model app inference ms',Date.now()-started,'top',await page.locator('.catalogue-result h4').first().innerText());
  assert.equal(await page.locator('.catalogue-result h4').first().innerText(),expectedTop);
  assert.equal(await page.locator('.catalogue-result').count(),5);
  assert.equal(offsite.length,0);assert.equal(errors.length,0);
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
  assert.equal(await page.evaluate(()=>localStorage.length+sessionStorage.length),0);
  assert.equal(await page.getByLabel('Account password').count(),0,'anonymous search must not display account form');
  const modelPath='/semantic-v1/model_quantized.onnx';
  assert.equal(received.get(modelPath),1);
  const worker=workers[0];assert(worker);
  const warm=Date.now();
  await page.getByLabel('Describe your event (optional)').fill('Quiet executive strategy meeting in Austin, TX for 20 people');
  await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
  await page.getByText('Local AI and keyword relevance',{exact:false}).waitFor({timeout:60000});
  console.log('warm same-session search ms',Date.now()-warm);
  assert.equal(workers.length,1);
  assert.equal(received.get(modelPath),1);
  assert.equal(await page.locator('.catalogue-result h4').first().innerText(),expectedTop);
  if(realApi){
    await page.getByText('Reused 30 cached venue embeddings.',{exact:false}).waitFor({timeout:5000})
    cacheMode='none'
    const uncached=Date.now()
    await page.getByRole('button',{name:'Search catalogue',exact:true}).click()
    await page.getByText('Reused 0 cached venue embeddings.',{exact:false}).waitFor({timeout:60000})
    console.log('same-session 30 candidates uncached inference ms',Date.now()-uncached)
    assert.equal(await page.locator('.catalogue-result h4').first().innerText(),expectedTop)
    cacheMode='stale'
    await page.getByRole('button',{name:'Search catalogue',exact:true}).click()
    await page.getByText('Reused 29 cached venue embeddings.',{exact:false}).waitFor({timeout:60000})
    assert.equal(await page.locator('.catalogue-result h4').first().innerText(),expectedTop)
    console.log('stale digest recomputed exactly one candidate')
    cacheMode='normal'
  }
  const closed=new Promise(r=>worker.once('close',r));
  await page.getByText('Optional local AI ranking',{exact:false}).click();
  await Promise.race([closed,new Promise((_,reject)=>setTimeout(()=>reject(Error('worker did not close on opt-out')),5000))]);
  await page.getByText('Optional local AI ranking',{exact:false}).click();
  const restart=Date.now()
  await page.getByRole('button',{name:'Search catalogue',exact:true}).click()
  await page.getByText('Local AI and keyword relevance',{exact:false}).waitFor({timeout:60000})
  console.log('new worker cached-static search ms',Date.now()-restart,'model HTTP requests',received.get(modelPath))
  assert.equal(workers.length,2)
  assert.equal(received.get(modelPath),1,'pinned model should be reused from browser HTTP cache')
  assert.equal(await page.locator('.catalogue-result h4').first().innerText(),expectedTop);
  await ctx.close()
  failModel=true
  fresh=await chromium.launchPersistentContext(tmp+'/fresh',options)
  const fallback=await fresh.newPage();observe(fallback)
  await fallback.goto(origin+'/');
  await fallback.getByLabel('Describe your event (optional)').fill('Quiet room in Austin, TX for 20 people to discuss strategy with executives');
  await fallback.getByRole('button',{name:'Reset filters from description'}).click();
  await fallback.getByText('Optional local AI ranking',{exact:false}).click();
  await fallback.getByRole('button',{name:'Search catalogue',exact:true}).click()
  await fallback.getByText('AI unavailable; keyword relevance',{exact:false}).waitFor({timeout:60000})
  assert.equal(await fallback.locator('.catalogue-result').count(),5)
  assert.equal(await fallback.locator('.catalogue-result h4').first().innerText(),expectedTop)
  assert.equal(offsite.length,0);assert.equal(errors.length,0)
  assert.equal(await fallback.evaluate(()=>localStorage.length+sessionStorage.length),0)
  console.log('verified session reuse, static cache, opt-out termination and fallback; no offsite requests or storage')
 } finally {await ctx.close().catch(()=>{});await fresh?.close().catch(()=>{});server.close();fs.rmSync(tmp,{recursive:true,force:true})}
})().catch(e=>{console.error(e);process.exit(1)});
