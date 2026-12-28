const fs=require('fs'),path=require('path'), http=require('http'), assert=require('node:assert/strict');
const {chromium}=require('playwright');
(async()=>{
 const root=path.resolve(__dirname,'../dist');
 const header=fs.readFileSync(root+'/_headers','utf8').split('\n').find(s=>s.includes('Content-Security-Policy:')).split('Content-Security-Policy: ')[1];
 const server=http.createServer((req,res)=>{
  const file=path.join(root,req.url==='/'?'index.html':req.url);
  if(!file.startsWith(root+'/')||!fs.existsSync(file)){res.writeHead(404);return res.end()}
  const mime={'.html':'text/html','.js':'text/javascript','.mjs':'text/javascript','.css':'text/css','.wasm':'application/wasm','.json':'application/json','.onnx':'application/octet-stream'}[path.extname(file)]||'application/octet-stream';
  res.writeHead(200,{'Content-Type':mime,'Content-Security-Policy':header,'X-Content-Type-Options':'nosniff'});
  fs.createReadStream(file).pipe(res)
 }); await new Promise(r=>server.listen(18765,'127.0.0.1',r));
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM_EXECUTABLE || undefined, args:['--no-sandbox'],headless:true});
 try {
  const ctx=await browser.newContext({viewport:{width:390,height:844}}), page=await ctx.newPage();
  const errors=[],blocked=[],network=[]; let failModel=false;
  page.on('pageerror',e=>errors.push(e.message));
  page.on('console',m=>{if(m.type()==='error')console.log('console error',m.text())});
  await ctx.route('**/*',route=>{
   const url=new URL(route.request().url()); network.push(url.href);
   if(url.origin==='http://127.0.0.1:18765'){
     if(failModel && url.pathname.endsWith('model_quantized.onnx'))return route.abort();
     return route.continue();
   }
   if(url.origin!=='https://api.example.org'){blocked.push(url.href);return route.abort()}
   if(!url.pathname.includes('shortlist'))return route.fulfill({status:404,headers:{'Access-Control-Allow-Origin':'*'},body:'{}'});
   assert(!url.searchParams.has('description')&&!url.searchParams.has('q'));
   const descriptions=['Dance reception and loud music','Quiet room for strategic executive meetings','Party dance floor and cocktails','Conference space for lectures','Banquet wedding hall','Boardroom with strategy discussion'];
   const candidates=descriptions.map((relevanceText,i)=>({relevanceText,match:{venueId:'00000000-0000-4000-8000-'+String(i).padStart(12,'0'),name:'Fixture '+i,city:'Hyderabad',state:'TG',generalCapacity:80,facts:null,needsConfirmation:i===5}}));
   return route.fulfill({status:200,headers:{'Access-Control-Allow-Origin':'*','Content-Type':'application/json'},body:JSON.stringify(url.pathname.endsWith('/candidates')?{candidates,truncated:false}:candidates.slice(0,5).map(x=>x.match))});
  });
  await page.goto('http://127.0.0.1:18765/');
  await page.getByLabel('Describe your event (optional)').fill('Quiet room in Hyderabad for 20 people to discuss strategy with executives');
  await page.getByRole('button',{name:'Extract search filters'}).click();
  await page.getByText('Optional local AI ranking',{exact:false}).click();
  const started=Date.now();
  await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
  await page.getByText('Local AI and keyword relevance',{exact:false}).waitFor({timeout:60000});
  console.log('model app inference ms',Date.now()-started,'top',await page.locator('.catalogue-result h4').first().innerText());
  assert.equal(await page.locator('.catalogue-result h4').first().innerText(),'Fixture 1');
  assert.equal(await page.locator('.catalogue-result').count(),5);
  assert.equal(blocked.length,0);assert.equal(errors.length,0);
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
  assert.equal(await page.evaluate(()=>localStorage.length+sessionStorage.length),0);
  failModel=true
  await page.getByRole('button',{name:'Search catalogue',exact:true}).click()
  await page.getByText('AI unavailable; keyword relevance',{exact:false}).waitFor({timeout:60000})
  assert.equal(await page.locator('.catalogue-result').count(),5)
  assert.equal(await page.locator('.catalogue-result h4').first().innerText(),'Fixture 1')
  assert.equal(blocked.length,0)
  console.log('verified fallback; network',network.map(s=>s.replace(/\?.*/, '?<structured>')), 'no errors, no overflow, no storage');
 } finally {await browser.close();server.close()}
})().catch(e=>{console.error(e);process.exit(1)});
