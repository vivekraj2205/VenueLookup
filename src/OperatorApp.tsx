import { useEffect, useRef, useState } from 'react'
import { createOperatorApi, operatorOrigin, emptyReview, inputsFrom, type ReviewInput, type Snapshot, type EvidenceKind, type VenueRow } from './business/operator-catalogue'
import { AccountApiError } from './business/account-enquiry'
import './OperatorApp.css'

const origin=operatorOrigin(import.meta.env.VITE_ENQUIRY_API_ORIGIN,window.location.origin)
const api=origin?createOperatorApi(origin,window.location.origin):null
export default function OperatorApp(){
  const [token,setToken]=useState(''),[email,setEmail]=useState(''),[password,setPassword]=useState('')
  const [rows,setRows]=useState<VenueRow[]>([]),[page,setPage]=useState(0),[hasNext,setHasNext]=useState(false)
  const [id,setId]=useState(''),[kind,setKind]=useState<EvidenceKind>('fit-facts'),[snapshot,setSnapshot]=useState<Snapshot|null>(null)
  const [input,setInput]=useState<ReviewInput>(emptyReview),[confirmed,setConfirmed]=useState(false),[withdraw,setWithdraw]=useState(false)
  const [message,setMessage]=useState(''),[busy,setBusy]=useState(false)
  const pending=useRef<AbortController|null>(null)
  const clearEvidence=()=>{setSnapshot(null);setInput(emptyReview());setConfirmed(false);setWithdraw(false)}
  const signOut=()=>{pending.current?.abort();pending.current=null;setToken('');setEmail('');setPassword('');setRows([]);setPage(0);setHasNext(false);setId('');clearEvidence();setBusy(false);setMessage('Signed out. Re-open sources and inspect again before changing evidence.')}
  useEffect(()=>{
    const hide=()=>signOut()
    const restore=(event:PageTransitionEvent)=>{if(event.persisted)signOut()}
    window.addEventListener('pagehide',hide)
    window.addEventListener('pageshow',restore)
    return ()=>{window.removeEventListener('pagehide',hide);window.removeEventListener('pageshow',restore);pending.current?.abort();pending.current=null}
  },[])
  async function run(work:(signal:AbortSignal)=>Promise<void>,writes=false){
    if(pending.current||!api)return
    const c=new AbortController();pending.current=c;setBusy(true);setMessage('')
    const timeout=window.setTimeout(()=>c.abort(),20000)
    try{await work(c.signal);if(c.signal.aborted)throw new Error('Request timed out')}catch(e){
      if(pending.current!==c)return
      const status=e instanceof AccountApiError?e.status:0
      if(status===401||status===403){signOut();setMessage('Admin access rejected. Sign in with an authorized admin account.');return}
      if(writes||status===409)clearEvidence()
      setMessage(status===409?'Listing or evidence changed. Inspect again and independently review the current snapshot; nothing is retried automatically.':status===400?'Check the inputs, source, exact mapping and required attestation.':writes?'Update not confirmed. Inspect current evidence before attempting another change.':'Unable to load evidence. Check the private service and try again.')
    }finally{window.clearTimeout(timeout);if(pending.current===c){pending.current=null;setBusy(false)}}
  }
  const edit=(key:keyof ReviewInput,value:string)=>{setInput(p=>({...p,[key]:value}));setConfirmed(false)}
  const show=(s:Snapshot)=>{setSnapshot(s);setInput(inputsFrom(s));setConfirmed(false);setWithdraw(false)}
  const loadPage=(p:number)=>run(async signal=>{const r=await api!.list(token,p,signal);if(signal.aborted)return;setRows(r.rows);setPage(p);setHasNext(r.hasNext)})
  if(!api)return <main className="operator"><h1>Private catalogue operator</h1><p role="alert">Disabled: this console must be served from its configured private HTTPS API origin.</p></main>
  return <main className="operator">
    <header><div><p className="operator-kicker">VenueLookup | restricted operator console</p><h1>Catalogue evidence</h1><p>Review exact approved room facts. No outreach, notification, booking or availability confirmation.</p></div>{token&&<button onClick={signOut}>Sign out</button>}</header>
    {message&&<p role="status" className="operator-status">{message}</p>}
    {!token?<section><h2>Admin sign in</h2><form onSubmit={e=>{e.preventDefault();const pass=password;setPassword('');void run(async signal=>{const t=await api.login(email,pass,signal);if(signal.aborted)return;setToken(t);setEmail('');setMessage('Admin session active. Select an approved listing.');})}}>
      <label>Email<input type="email" value={email} onChange={e=>setEmail(e.target.value)} required autoComplete="off" maxLength={320} disabled={busy}/></label>
      <label>Password<input type="password" value={password} onChange={e=>setPassword(e.target.value)} required autoComplete="off" disabled={busy}/></label>
      <button disabled={busy}>Sign in</button>
    </form></section>:<>
    <section><h2>1. Choose approved venue</h2>
      <button disabled={busy} onClick={()=>void loadPage(0)}>Load approved listings</button>
      {rows.length>0&&<ul className="operator-rows">{rows.map(v=><li key={v.id}><button disabled={busy} onClick={()=>{setId(v.id);clearEvidence();setMessage('')}}>{v.name} | {v.city}</button></li>)}</ul>}
      <div className="operator-buttons"><button disabled={busy||page===0} onClick={()=>void loadPage(page-1)}>Previous page</button><button disabled={busy||!hasNext||page>=1000} onClick={()=>void loadPage(page+1)}>Next page</button></div>
      <label>Venue UUID<input value={id} onChange={e=>{setId(e.target.value);clearEvidence()}} disabled={busy} maxLength={36}/></label>
      <label>Evidence category<select value={kind} onChange={e=>{setKind(e.target.value as EvidenceKind);clearEvidence()}} disabled={busy}><option value="fit-facts">Capacity and catering</option><option value="budget-floor">Unconditional USD minimum</option></select></label>
      <button disabled={busy||!id.trim()} onClick={()=>{clearEvidence();void run(async signal=>{const s=await api.inspect(token,id.trim(),kind,signal);if(signal.aborted)return;show(s);setMessage('Current snapshot loaded. Review original sources and exact association.');})}}>Inspect exact listing</button>
    </section>
    {snapshot&&<section><h2>2. Review exact listing and evidence</h2>
      <dl><dt>Room</dt><dd>{snapshot.listing.name}</dd><dt>Address</dt><dd>{snapshot.listing.address}, {snapshot.listing.city}, {snapshot.listing.state}</dd><dt>General maximum</dt><dd>{snapshot.listing.generalCapacity}</dd><dt>Owner profile</dt><dd>{snapshot.listing.ownerProfileId}</dd><dt>Verified recipient</dt><dd>{snapshot.listing.verifiedRecipientId??'Not independently verified; publishing is disabled'}</dd><dt>Listing timestamp</dt><dd>{snapshot.listing.updatedAt}</dd><dt>Evidence revision</dt><dd>{snapshot.revision??'No evidence recorded'}</dd></dl>
      <form onSubmit={e=>{e.preventDefault();const inspected=snapshot;void run(async signal=>{const s=await api.update(token,id.trim(),kind,inspected,input,confirmed,withdraw,signal);if(signal.aborted)return;show(s);setMessage(withdraw?'Evidence withdrawn.':'Reviewed evidence saved.');},true)}}>
        <label className="operator-check"><input type="checkbox" checked={withdraw} disabled={busy||!snapshot.revision} onChange={e=>{setWithdraw(e.target.checked);setConfirmed(false)}}/>Withdraw this exact published evidence</label>
        {!withdraw&&<fieldset disabled={busy||!snapshot.listing.verifiedRecipientId}>
          <legend>Source-backed facts only</legend>
          {kind==='fit-facts'?<>
            <p>Blank fields remain unknown. Do not infer banquet or standing capacity from a general maximum. A fact change can revoke existing customer shares.</p>
            <label>Banquet capacity<input inputMode="numeric" value={input.banquet} onChange={e=>edit('banquet',e.target.value)}/></label>
            <label>Standing capacity<input inputMode="numeric" value={input.standing} onChange={e=>edit('standing',e.target.value)}/></label>
            <label>Capacity source (public HTTPS, no query)<input type="url" value={input.capacitySource} onChange={e=>edit('capacitySource',e.target.value)} maxLength={2048}/></label>
            <label>Outside catering<select value={input.policy} onChange={e=>edit('policy',e.target.value)}><option value="">Unknown</option><option value="ALLOWED">Allowed</option><option value="NOT_ALLOWED">Not allowed</option></select></label>
            <label>Catering source (public HTTPS, no query)<input type="url" value={input.cateringSource} onChange={e=>edit('cateringSource',e.target.value)} maxLength={2048}/></label>
            <label>Catering conditions (if allowed)<textarea value={input.conditions} onChange={e=>edit('conditions',e.target.value)} maxLength={600}/></label>
          </>:<>
            <p>Only a USD total lower bound for every event at this exact room. No hourly rates, date-specific packages, deposits, estimated totals or currency conversion.</p>
            <label>Unconditional minimum USD<input inputMode="decimal" value={input.minimum} onChange={e=>edit('minimum',e.target.value)}/></label>
            <label>Budget source (public HTTPS, no query)<input type="url" value={input.budgetSource} onChange={e=>edit('budgetSource',e.target.value)} maxLength={2048}/></label>
          </>}
          <label>Source reviewed on<input type="date" value={input.date} onChange={e=>edit('date',e.target.value)}/></label>
        </fieldset>}
        <label className="operator-check"><input type="checkbox" checked={confirmed} onChange={e=>setConfirmed(e.target.checked)} disabled={busy||(!withdraw&&!snapshot.listing.verifiedRecipientId)}/>{withdraw?'I independently reviewed this exact listing and revision and intend to withdraw its evidence.':'I independently verified this exact room/owner association and original sources; these facts are accurate and authorized for publication.'}</label>
        <button disabled={busy||!confirmed||(!withdraw&&!snapshot.listing.verifiedRecipientId)}>{withdraw?'Withdraw evidence':'Save reviewed evidence'}</button>
      </form>
    </section>}
    </>}
    <footer>Private access only. No browser storage, automatic retries or automatic source fetching. Listing approval and independent owner verification remain separate operator procedures.</footer>
  </main>
}
