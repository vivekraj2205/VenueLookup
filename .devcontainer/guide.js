const $=id=>document.getElementById(id);
let token=null;
$('login').onclick=async()=>{
 token=null; $('status').textContent='Signing in…';
 try{
 const response=await fetch('/api/v1/auth/login',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json'},body:JSON.stringify(credentials[$('role').value])});
 const result=await response.json();
 if(!response.ok||!result.accessToken) throw Error('HTTP '+response.status);
 token=result.accessToken; $('status').textContent='Signed in: '+$('role').value;
 }catch(e){$('status').textContent='Login failed: '+e.message;}
};
$('logout').onclick=()=>{token=null;$('status').textContent='Token cleared';$('output').textContent='';};
$('role').onchange=$('logout').onclick;
$('send').onclick=async()=>{
 const path=$('path').value.trim(), method=$('method').value;
 if(!token||!path.startsWith('/api/v1/')||path.includes('\\')||path.includes('..')||path.includes('#')){$('output').textContent='Sign in and enter a same-origin /api/v1/ path.';return;}
 const url=new URL(path,location.origin);
 if(url.origin!==location.origin||!url.pathname.startsWith('/api/v1/'))return;
 try{
  const headers={Authorization:'Bearer '+token};
  let body;
  if(!['GET','DELETE'].includes(method)&&$('body').value.trim()){body=JSON.stringify(JSON.parse($('body').value));headers['Content-Type']='application/json';}
  const response=await fetch(url,{method,headers,body,credentials:'same-origin',cache:'no-store',redirect:'error'});
  const text=await response.text();$('output').textContent='HTTP '+response.status+'\n'+text;
 }catch(e){$('output').textContent=String(e);}
};
