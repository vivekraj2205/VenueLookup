import { useEffect, useRef, useState } from 'react'
import { createOperatorApi, operatorOrigin, emptyReview, inputsFrom, type ReviewInput, type Snapshot, type EvidenceKind, type VenueRow, type ModerationSnapshot, type ReviewRow, safeModerationImage } from './business/operator-catalogue'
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
  const [pendingRows,setPendingRows]=useState<VenueRow[]>([]),[pendingPage,setPendingPage]=useState(0),[pendingNext,setPendingNext]=useState(false)
  const [moderation,setModeration]=useState<ModerationSnapshot|null>(null),[moderationDecision,setModerationDecision]=useState<'APPROVE'|'REJECT'>('APPROVE'),[reason,setReason]=useState(''),[moderationConfirm,setModerationConfirm]=useState(false)
  const [recipientConfirm,setRecipientConfirm]=useState(false)
  const [reviewRows,setReviewRows]=useState<ReviewRow[]>([]),[reviewPage,setReviewPage]=useState(0),[reviewLoaded,setReviewLoaded]=useState(false)
  const [review,setReview]=useState<ReviewRow|null>(null),[reviewFacts,setReviewFacts]=useState<Snapshot|null>(null),[reviewOutcome,setReviewOutcome]=useState<'CHECKED'|'NEEDS_CONFIRMATION'>('NEEDS_CONFIRMATION'),[reviewConfirm,setReviewConfirm]=useState(false)
  const [photo,setPhoto]=useState(''),photoRef=useRef('')
  const clearPhoto=()=>{if(photoRef.current)URL.revokeObjectURL(photoRef.current);photoRef.current='';setPhoto('')}
  const clearModeration=()=>{clearPhoto();setModeration(null);setReason('');setModerationDecision('APPROVE');setModerationConfirm(false)}
  const clearReview=()=>{setReview(null);setReviewFacts(null);setReviewOutcome('NEEDS_CONFIRMATION');setReviewConfirm(false)}
  const pending=useRef<AbortController|null>(null)
  const clearEvidence=()=>{setSnapshot(null);setInput(emptyReview());setConfirmed(false);setWithdraw(false);setRecipientConfirm(false)}
  const signOut=()=>{pending.current?.abort();pending.current=null;setToken('');setEmail('');setPassword('');setRows([]);setPage(0);setHasNext(false);setId('');clearEvidence();clearModeration();clearReview();setPendingRows([]);setPendingPage(0);setPendingNext(false);setReviewRows([]);setReviewPage(0);setReviewLoaded(false);setBusy(false);setMessage('Signed out. Re-open sources and inspect again before changing evidence.')}
  useEffect(()=>{
    const hide=()=>signOut()
    const restore=(event:PageTransitionEvent)=>{if(event.persisted)signOut()}
    window.addEventListener('pagehide',hide)
    window.addEventListener('pageshow',restore)
    return ()=>{window.removeEventListener('pagehide',hide);window.removeEventListener('pageshow',restore);pending.current?.abort();pending.current=null;if(photoRef.current)URL.revokeObjectURL(photoRef.current)}
  },[])
  async function run(work:(signal:AbortSignal)=>Promise<void>,writes=false){
    if(pending.current||!api)return
    const c=new AbortController();pending.current=c;setBusy(true);setMessage('')
    const timeout=window.setTimeout(()=>c.abort(),20000)
    try{await work(c.signal);if(c.signal.aborted)throw new Error('Request timed out')}catch(e){
      if(pending.current!==c)return
      const status=e instanceof AccountApiError?e.status:0
      if(status===401||status===403){signOut();setMessage('Admin access rejected. Sign in with an authorized admin account.');return}
      if(writes||status===409){clearEvidence();clearModeration();clearReview();setPendingRows([]);setReviewRows([]);setReviewLoaded(false)}
      setMessage(status===409?'Listing or evidence changed. Inspect again and independently review the current snapshot; nothing is retried automatically.':status===400?'Check the inputs, source, exact mapping and required attestation.':writes?'Update not confirmed. Inspect current evidence before attempting another change.':'Unable to load evidence. Check the private service and try again.')
    }finally{window.clearTimeout(timeout);if(pending.current===c){pending.current=null;setBusy(false)}}
  }
  const edit=(key:keyof ReviewInput,value:string)=>{setInput(p=>({...p,[key]:value}));setConfirmed(false)}
  const show=(s:Snapshot)=>{setSnapshot(s);setInput(inputsFrom(s));setConfirmed(false);setWithdraw(false);setRecipientConfirm(false)}
  const loadPage=(p:number)=>run(async signal=>{const r=await api!.list(token,p,signal);if(signal.aborted)return;setRows(r.rows);setPage(p);setHasNext(r.hasNext)})
  const loadPending=(p:number)=>{clearModeration();void run(async signal=>{const r=await api!.list(token,p,signal,'PENDING');if(signal.aborted)return;setPendingRows(r.rows);setPendingPage(p);setPendingNext(r.hasNext);setMessage(r.rows.length?'Pending listings loaded.':'No pending listings on this page.')})}
  const loadReviewQueue=(p:number)=>{clearReview();setReviewLoaded(false);setReviewRows([]);void run(async signal=>{const r=await api!.reviewQueue(token,p,signal);if(signal.aborted)return;setReviewRows(r);setReviewPage(p);setReviewLoaded(true)})}
  const inspectReview=(r:ReviewRow)=>{clearReview();void run(async signal=>{let f:Snapshot|null=null;try{f=await api!.inspect(token,r.venueId,'fit-facts',signal)}catch(e){if(!(e instanceof AccountApiError)||![404,409].includes(e.status))throw e}if(signal.aborted)return;setReview(r);setReviewFacts(f);setMessage('Review current evidence and choose a disposition.')})}
  const fit=reviewFacts&&'facts' in reviewFacts?reviewFacts.facts:null
  const canCheck=!!review&&!review.confirmationNeeds?.length&&!!fit&&reviewFacts?.listing.country==='US'&&review.layout!=='UNSPECIFIED'&&(review.layout==='BANQUET'?fit.banquetCapacity??0:fit.standingCapacity??0)>=review.guestCount&&reviewFacts.listing.generalCapacity>=review.guestCount&&(!review.outsideCateringRequired||(fit.outsideCateringPolicy==='ALLOWED'&&!fit.cateringConditions))
  if(!api)return <main className="operator"><h1>Private catalogue operator</h1><p role="alert">Disabled: this console must be served from its configured private HTTPS API origin.</p></main>
  return <main className="operator">
    <header><div><p className="operator-kicker">VenueLookup | restricted operator console</p><h1>Catalogue evidence</h1><p>Review exact approved room facts. No outreach, notification, booking or availability confirmation.</p></div>{token&&<button onClick={signOut}>Sign out</button>}</header>
    {message&&<p role="status" className="operator-status">{message}</p>}
    {!token?<section><h2>Admin sign in</h2><form onSubmit={e=>{e.preventDefault();const pass=password;setPassword('');void run(async signal=>{const t=await api.login(email,pass,signal);if(signal.aborted)return;setToken(t);setEmail('');setMessage('Admin session active. Choose a pending listing, approved evidence or enquiry review.');})}}>
      <label>Email<input type="email" value={email} onChange={e=>setEmail(e.target.value)} required autoComplete="off" maxLength={320} disabled={busy}/></label>
      <label>Password<input type="password" value={password} onChange={e=>setPassword(e.target.value)} required autoComplete="off" disabled={busy}/></label>
      <button disabled={busy}>Sign in</button>
    </form></section>:<>
    <section><h2>Listing moderation</h2><p>Approve only a reviewed US listing. Approval is not capacity, pricing, ownership or availability verification.</p>
      <button disabled={busy} onClick={()=>loadPending(0)}>Load pending listings</button>
      <ul className="operator-rows">{pendingRows.map(v=><li key={v.id}><button disabled={busy} onClick={()=>{clearModeration();void run(async signal=>{const s=await api.inspectModeration(token,v.id,signal);if(signal.aborted)return;setModeration(s);setMessage('Pending listing inspected.')})}}>{v.name} | {v.city} | Pending</button></li>)}</ul>
      <div className="operator-buttons"><button disabled={busy||pendingPage===0} onClick={()=>loadPending(pendingPage-1)}>Previous pending page</button><button disabled={busy||!pendingNext} onClick={()=>loadPending(pendingPage+1)}>Next pending page</button></div>
      {moderation&&<div><h3>{moderation.venue.name}</h3><dl><dt>Location</dt><dd>{moderation.venue.address}, {moderation.venue.city}, {moderation.venue.state}, {moderation.venue.country??'Unclassified'}</dd><dt>Owner</dt><dd>{moderation.businessName} ({moderation.ownerProfileId})</dd><dt>Type</dt><dd>{moderation.venue.type}, {moderation.venue.indoor?'Indoor':'Outdoor'}</dd><dt>Description</dt><dd>{moderation.venue.description}</dd><dt>General capacity claim</dt><dd>{moderation.venue.capacity}</dd><dt>Owner claimed rate</dt><dd>{moderation.venue.country==='US'?'USD ':''}{moderation.venue.price} / {moderation.venue.pricing} · discount {moderation.venue.discount}% (unverified)</dd><dt>Events</dt><dd>{moderation.venue.eventTypes.join(', ')}</dd><dt>Amenities</dt><dd>{moderation.venue.amenities.join(', ')||'None'}</dd></dl>
      <h4>Photos</h4>{moderation.venue.images.length===0&&<p>No uploaded photos.</p>}<ul>{moderation.venue.images.map((im,i)=><li key={i}>{im.altText} {safeModerationImage(im.url)?<button disabled={busy} onClick={()=>{clearPhoto();setModerationConfirm(false);void run(async signal=>{const b=await api.image(token,im.url,signal);if(signal.aborted)return;const u=URL.createObjectURL(b);photoRef.current=u;setPhoto(u)})}}>Inspect image {i+1}</button>:<span>External/unrecognized image: not fetched.</span>}</li>)}</ul>{photo&&<img className="operator-photo" src={photo} alt="Selected listing upload for review"/>}
      <form onSubmit={e=>{e.preventDefault();const s=moderation;void run(async signal=>{await api.moderate(token,s,moderationDecision==='APPROVE',reason,moderationConfirm,signal);if(signal.aborted)return;clearModeration();setPendingRows([]);setRows([]);clearEvidence();setMessage(moderationDecision==='APPROVE'?'Listing approved. Reload queues to see current status.':'Listing rejected. Owner may revise and resubmit.')},true)}}>
        <label>Moderation decision<select value={moderationDecision} onChange={e=>{setModerationDecision(e.target.value as 'APPROVE'|'REJECT');setReason('');setModerationConfirm(false)}} disabled={busy}><option value="APPROVE" disabled={moderation.venue.country!=='US'}>Approve US listing</option><option value="REJECT">Reject listing</option></select></label>
        {moderationDecision==='REJECT'&&<label>Rejection reason (visible to owner)<textarea maxLength={1000} required value={reason} onChange={e=>{setReason(e.target.value);setModerationConfirm(false)}} disabled={busy}/></label>}
        <label className="operator-check"><input type="checkbox" checked={moderationConfirm} onChange={e=>setModerationConfirm(e.target.checked)} disabled={busy}/>I independently reviewed this exact pending listing and its content.</label>
        <button disabled={busy||!moderationConfirm||(moderationDecision==='APPROVE'&&moderation.venue.country!=='US')||(moderationDecision==='REJECT'&&!reason.trim())}>Submit moderation decision</button>
      </form></div>}
    </section>
    <section><h2>Internal enquiry reviews</h2><p>Review requested facts only; no customer contact, availability confirmation, or venue message.</p>
      <button disabled={busy} onClick={()=>loadReviewQueue(0)}>Load pending enquiries</button>
      {reviewLoaded&&!reviewRows.length&&<p>No pending enquiries on this page.</p>}
      <ul className="operator-rows">{reviewRows.map(r=><li key={r.reference}><button disabled={busy} onClick={()=>inspectReview(r)}>{r.eventDate} · {r.guestCount} guests · {r.layout} · {r.reference}</button></li>)}</ul>
      {reviewLoaded&&<div className="operator-buttons"><button disabled={busy||reviewPage===0} onClick={()=>loadReviewQueue(reviewPage-1)}>Previous enquiry page</button><button disabled={busy||reviewRows.length<25||reviewPage>=1000} onClick={()=>loadReviewQueue(reviewPage+1)}>Next enquiry page</button></div>}
      {review&&<div><h3>Review event request</h3><dl><dt>Reference</dt><dd>{review.reference}</dd><dt>Venue</dt><dd>{reviewFacts?.listing.name??review.venueId}</dd><dt>Date and headcount</dt><dd>{review.eventDate} · {review.guestCount}</dd><dt>Layout</dt><dd>{review.layout}</dd><dt>Outside catering required</dt><dd>{review.outsideCateringRequired?'Yes':'Not specified as required'}</dd><dt>Unresolved confirmation needs</dt><dd>{review.confirmationNeeds?.join(", ")||"None recorded"}{Boolean(review.confirmationNeeds?.length)&&". These cannot be verified by this review."}</dd><dt>Current fit evidence</dt><dd>{fit?<>Banquet: {fit.banquetCapacity??'Unknown'}; standing: {fit.standingCapacity??'Unknown'}; catering: {fit.outsideCateringPolicy??'Unknown'} {fit.cateringConditions??''}. Reviewed {fit.reviewedOn}. Sources: {fit.capacitySourceUrl??'None'} {fit.cateringSourceUrl??''}</>:'No current approved source-backed facts loaded.'}</dd></dl>
      <p>CHECKED only means supported capacity and requested catering fit based on current evidence. It does not confirm date availability, rate, or booking. The server rechecks facts before accepting.</p>
      <form onSubmit={e=>{e.preventDefault();const r=review;void run(async signal=>{await api.decide(token,r,reviewOutcome,reviewConfirm,signal);if(signal.aborted)return;clearReview();setReviewRows([]);setReviewLoaded(false);setMessage(reviewOutcome==='CHECKED'?'Review marked checked.':'Review marked needs confirmation.')},true)}}>
      <label>Enquiry disposition<select value={reviewOutcome} disabled={busy} onChange={e=>{setReviewOutcome(e.target.value as 'CHECKED'|'NEEDS_CONFIRMATION');setReviewConfirm(false)}}><option value="NEEDS_CONFIRMATION">Needs confirmation</option><option value="CHECKED" disabled={!canCheck}>Checked source-backed fit</option></select></label>
      <label className="operator-check"><input type="checkbox" checked={reviewConfirm} disabled={busy} onChange={e=>setReviewConfirm(e.target.checked)}/>I reviewed the event requirements and current evidence.</label><button disabled={busy||!reviewConfirm||(reviewOutcome==='CHECKED'&&!canCheck)}>Submit enquiry disposition</button></form></div>}
    </section>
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
      {kind==='fit-facts'&&snapshot.listing.country==='US'&&<div className="operator-recipient"><h3>Independent owner-recipient verification</h3><p>Verify the exact room and owner association against independent authorized records. Revocation removes customer shares; no automatic messages.</p>
      <label className="operator-check"><input type="checkbox" checked={recipientConfirm} disabled={busy} onChange={e=>setRecipientConfirm(e.target.checked)}/>{snapshot.listing.verifiedRecipientId?'I intend to revoke this exact verified recipient.':'I independently confirmed this exact room and owner profile are authorized to receive consented event requests.'}</label>
      <button disabled={busy||!recipientConfirm} onClick={()=>{const s=snapshot,revoke=!!s.listing.verifiedRecipientId;void run(async signal=>{const r=await api.recipient(token,id.trim(),s,recipientConfirm,revoke,signal);if(signal.aborted)return;show(r);clearReview();setMessage(revoke?'Recipient verification revoked.':'Owner recipient verified.')},true)}}>{snapshot.listing.verifiedRecipientId?'Revoke recipient verification':'Verify exact owner recipient'}</button></div>}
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
    <footer>Private access only. No browser storage, automatic retries or automatic source fetching. Listing approval, evidence and recipient verification are separate decisions.</footer>
  </main>
}
