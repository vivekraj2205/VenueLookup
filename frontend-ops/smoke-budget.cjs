// Disposable synthetic API only. No real venue or account data.
const assert=require('node:assert/strict'), fs=require('fs'), path=require('path'), http=require('http');
const {chromium}=require('playwright');
(async()=>{
 const api=process.env.REAL_SMOKE_API;
 if(!api || !/^http:\/\/127\.0\.0\.1:\d+$/.test(api))throw Error('Disposable loopback API required');
 const root=path.resolve(__dirname,'../dist');
 const header=fs.readFileSync(root+'/_headers','utf8').split('\n').find(s=>s.includes('Content-Security-Policy:')).split('Content-Security-Policy: ')[1];
 const server=http.createServer((req,res)=>{
   const file=path.resolve(root,'.'+(req.url==='/'?'/index.html':req.url));
   if(!file.startsWith(root+'/')||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);return res.end()}
   const type={'.html':'text/html','.js':'text/javascript','.css':'text/css'}[path.extname(file)]||'application/octet-stream';
   res.writeHead(200,{'Content-Type':type,'Content-Security-Policy':header,'Cache-Control':'no-store'});fs.createReadStream(file).pipe(res)
 });
 await new Promise(r=>server.listen(18765,'127.0.0.1',r));
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM_EXECUTABLE||undefined,args:['--no-sandbox'],headless:true});
 try {
   const ctx=await browser.newContext({viewport:{width:390,height:844}}), page=await ctx.newPage();
   const errors=[],offsite=[],budgets=[];
   page.on('pageerror',e=>errors.push(e.message));
   await ctx.route('**/*',async route=>{
     const url=new URL(route.request().url());
     if(url.origin==='http://127.0.0.1:18765')return route.continue();
     if(url.origin!=='https://api.example.org' || !url.pathname.startsWith('/api/v1/venues/shortlist')){offsite.push(url.href);return route.abort()}
     assert(!url.searchParams.has('description')&&!url.searchParams.has('q'));
     budgets.push(url.searchParams.get('budgetInr'));
     const response=await fetch(api+url.pathname+url.search);
     return route.fulfill({status:response.status,headers:{'Access-Control-Allow-Origin':'*','Content-Type':'application/json'},body:await response.text()});
   });
   await page.goto('http://127.0.0.1:18765/');
   await page.getByLabel('Describe your event (optional)').fill('Event in Hyderabad for 20 guests under ₹49,999');
   await page.getByRole('button',{name:'Extract search filters'}).click();
   assert.equal(await page.getByLabel('Maximum total budget (INR, optional)').inputValue(),'49999');
   await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
   await page.getByText('No current reviewed INR minimum; budget fit is unknown.',{exact:true}).waitFor();
   assert.equal(await page.locator('.catalogue-result').count(),1);
   assert.equal(await page.locator('.catalogue-result h4').first().innerText(),'Synthetic Unknown Budget Hall');
   await page.getByLabel('Maximum total budget (INR, optional)').fill('50000');
   await page.getByRole('button',{name:'Search catalogue',exact:true}).click();
   await page.getByText('Reviewed minimum spend: ₹50,000 (lower bound only, not an all-in quote).',{exact:true}).waitFor();
   assert.equal(await page.locator('.catalogue-result').count(),2);
   assert.equal(await page.getByRole('link',{name:'Minimum spend source'}).getAttribute('href'),'https://example.test/synthetic-budget');
   await page.getByText('This minimum does not exceed your budget, but the final cost may exceed it.',{exact:true}).waitFor();
   assert.deepEqual(budgets,['49999','50000']);
   assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
   assert.equal(await page.evaluate(()=>localStorage.length+sessionStorage.length),0);
   assert.deepEqual(errors,[]);assert.deepEqual(offsite,[]);
   console.log('PASS: real budget search UI, source, unknowns, exact boundary, mobile, no offsite/raw query/storage');
 }finally{await browser.close();server.close()}
})().catch(e=>{console.error(e);process.exit(1)});
