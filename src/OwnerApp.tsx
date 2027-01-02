import { useEffect, useRef, useState } from 'react'
import { AccountApiError } from './business/account-enquiry'
import { createOwnerApi, emptyOwnerInput, inputFrom, ownerPayload, events, amenities, type OwnerInput, type OwnerRow, type Lead } from './business/owner-catalogue'
import { operatorOrigin } from './business/operator-catalogue'
import { usStates } from './business/us-market'
import './OperatorApp.css'
import './OwnerApp.css'

const origin=operatorOrigin(import.meta.env.VITE_ENQUIRY_API_ORIGIN,window.location.origin)
const api=origin?createOwnerApi(origin,window.location.origin):null
export default function OwnerApp(){
  const [token,setToken]=useState(''),[email,setEmail]=useState(''),[password,setPassword]=useState('')
  const [rows,setRows]=useState<OwnerRow[]>([]),[selected,setSelected]=useState<OwnerRow|null>(null)
  const [input,setInput]=useState<OwnerInput>(emptyOwnerInput),[editing,setEditing]=useState(false),[confirmed,setConfirmed]=useState(false)
  const [file,setFile]=useState<File|null>(null),[alt,setAlt]=useState(''),[imageConfirm,setImageConfirm]=useState(false)
  const [leads,setLeads]=useState<Lead[]>([]),[leadPage,setLeadPage]=useState(0),[leadLoaded,setLeadLoaded]=useState(false)
  const [message,setMessage]=useState(''),[busy,setBusy]=useState(false)
  const pending=useRef<AbortController|null>(null)
  const clearForm=()=>{setSelected(null);setInput(emptyOwnerInput());setEditing(false);setConfirmed(false);setFile(null);setAlt('');setImageConfirm(false)}
  const signOut=()=>{pending.current?.abort();pending.current=null;setToken('');setEmail('');setPassword('');setRows([]);setLeads([]);setLeadPage(0);setLeadLoaded(false);clearForm();setBusy(false);setMessage('Signed out.')}
  useEffect(()=>{
    const hide=()=>signOut()
    const restore=(e:PageTransitionEvent)=>{if(e.persisted)signOut()}
    const hidden=()=>{if(document.visibilityState==='hidden'){setLeads([]);setLeadLoaded(false)}}
    document.addEventListener('visibilitychange',hidden)
    window.addEventListener('pagehide',hide);window.addEventListener('pageshow',restore)
    return ()=>{document.removeEventListener('visibilitychange',hidden);window.removeEventListener('pagehide',hide);window.removeEventListener('pageshow',restore);pending.current?.abort();pending.current=null}
  },[])
  async function run(work:(signal:AbortSignal)=>Promise<void>,write=false){
    if(!api||pending.current)return
    const c=new AbortController();pending.current=c;setBusy(true);setMessage('')
    const t=window.setTimeout(()=>c.abort(),20000)
    try{await work(c.signal);if(c.signal.aborted)throw new Error('timeout')}catch(e){
      if(pending.current!==c)return
      const status=e instanceof AccountApiError?e.status:0
      if(status===401||status===403){signOut();setMessage('Owner access rejected. Sign in with an authorized owner account.');return}
      if(write){clearForm();setRows([]);setLeads([]);setLeadLoaded(false)}
      setMessage(write?'Update not confirmed. Reload your listings before retrying; no automatic retry.':status===400?'Check the supplied fields.':'Unable to load current records. Please try again.')
    }finally{window.clearTimeout(t);if(pending.current===c){pending.current=null;setBusy(false)}}
  }
  const select=(r:OwnerRow)=>{clearForm();setLeads([]);setLeadLoaded(false);setSelected(r);setInput(inputFrom(r.venue))}
  const update=<K extends keyof OwnerInput>(key:K,value:OwnerInput[K])=>{setInput(i=>({...i,[key]:value}));setConfirmed(false)}
  const toggle=(key:'eventTypes'|'amenities',label:string)=>update(key,input[key].includes(label)?input[key].filter(x=>x!==label):[...input[key],label])
  const refresh=async(signal:AbortSignal,id?:string)=>{setLeads([]);setLeadLoaded(false);const list=await api!.list(token,signal);if(signal.aborted)return;setRows(list);const r=list.find(x=>x.venue.id===id);if(r)select(r);else clearForm()}
  const loadLeads=(p:number)=>{setLeads([]);setLeadLoaded(false);void run(async s=>{const l=await api!.leads(token,p,s);if(s.aborted)return;setLeads(l);setLeadPage(p);setLeadLoaded(true)})}
  if(!api)return <main className="operator"><h1>Venue owner workspace</h1><p role="alert">Disabled: this workspace requires its configured private HTTPS API origin.</p></main>
  return <main className="operator owner">
    <header><div><p className="operator-kicker">VenueLookup | Private owner workspace</p><h1>Manage your venues</h1><p>Submit accurate US venue details, review listing status and view consented event requests.</p></div>{token&&<button onClick={signOut}>Sign out</button>}</header>
    {message&&<p role="status" className="operator-status">{message}</p>}
    {!token?<section><h2>Owner sign in</h2><p>Use your invited owner account. Contact the operator if you need access.</p><form onSubmit={e=>{e.preventDefault();const pass=password;setPassword('');void run(async s=>{const t=await api.login(email,pass,s);if(s.aborted)return;setToken(t);setEmail('');const list=await api.list(t,s);if(s.aborted)return;setRows(list);setMessage('Owner session active.')})}}>
      <label>Email<input type="email" value={email} onChange={e=>setEmail(e.target.value)} required autoComplete="off" maxLength={320} disabled={busy}/></label>
      <label>Password<input type="password" value={password} onChange={e=>setPassword(e.target.value)} required autoComplete="off" maxLength={72} disabled={busy}/></label><button disabled={busy}>Sign in</button>
    </form></section>:<>
    <section><h2>Your listings</h2><div className="operator-buttons"><button disabled={busy} onClick={()=>void run(s=>refresh(s))}>Reload listings</button><button disabled={busy} onClick={()=>{clearForm();setEditing(true)}}>Add US venue</button></div>
      {!rows.length&&<p>No listings loaded.</p>}
      <ul className="operator-rows">{rows.map(r=><li key={r.venue.id}><button disabled={busy} onClick={()=>select(r)}><strong>{r.venue.name}</strong> · {r.venue.city}, {r.venue.state} · {r.status}{r.venue.country!=='US'?' · Market not verified':''}</button></li>)}</ul>
    </section>
    {selected&&!editing&&<section><h2>{selected.venue.name}</h2><dl><dt>Status</dt><dd>{selected.status}</dd><dt>Location</dt><dd>{selected.venue.address}, {selected.venue.city}, {selected.venue.state}</dd><dt>Capacity claim</dt><dd>{selected.venue.capacity}</dd><dt>Event types</dt><dd>{selected.venue.eventTypes.join(', ')}</dd><dt>Amenities</dt><dd>{selected.venue.amenities.join(', ')||'None listed'}</dd></dl>
      {selected.rejectionReason&&<p>Review reason: {selected.rejectionReason}</p>}
      {selected.venue.country!=='US'?<p>Legacy/unclassified listing. Contact the operator before changing its market; it is not part of US discovery.</p>:<>
      <div className="operator-buttons"><button disabled={busy} onClick={()=>{setEditing(true);setConfirmed(false)}}>Edit listing</button>
      {selected.status==='REJECTED'&&<button disabled={busy} onClick={()=>{if(!window.confirm('Resubmit this listing for moderation?'))return;void run(async s=>{const r=await api.resubmit(token,selected.venue.id,s);if(s.aborted)return;await refresh(s,r.venue.id);setMessage('Resubmitted for review.')},true)}}>Resubmit for review</button>}</div>
      <h3>Listing images</h3><p>Upload only images you have permission to publish. Changes to approved listings may require a new review. Images are processed by the server.</p>
      <ul>{selected.venue.images.map((im,i)=><li key={i}>{im.altText}</li>)}</ul>
      <form key={selected.venue.id} onSubmit={e=>{e.preventDefault();if(!file||!imageConfirm)return;const id=selected.venue.id;void run(async s=>{await api.upload(token,id,file,alt,s);if(s.aborted)return;await refresh(s,id);setMessage('Image uploaded. Current moderation status refreshed.')},true)}}>
      <label>Image file<input type="file" accept="image/png,image/jpeg,image/webp" disabled={busy||selected.venue.images.length>=10} onChange={e=>{setFile(e.target.files?.[0]??null);setImageConfirm(false)}}/></label>
      <label>Image description<input value={alt} onChange={e=>{setAlt(e.target.value);setImageConfirm(false)}} maxLength={255} required disabled={busy}/></label>
      <label className="operator-check"><input type="checkbox" checked={imageConfirm} onChange={e=>setImageConfirm(e.target.checked)} disabled={busy}/>I have permission to publish this image.</label>
      <button disabled={busy||!file||!alt.trim()||!imageConfirm||selected.venue.images.length>=10}>Upload image</button></form></>}
    </section>}
    {editing&&<section><h2>{selected?'Edit listing':'Add a US venue'}</h2><p>Saving any approved listing returns it to moderation. Owner-supplied claims remain subject to independent review. A rate is not a confirmed quote, minimum total or date-specific availability. Required current rate fields are not used for customer budget matching.</p>
      <form onSubmit={e=>{e.preventDefault();if(!confirmed)return;try{ownerPayload(input)}catch{setMessage('Check all fields, including a US state, capacity, rate and one event type.');return}const id=selected?.venue.id??null;void run(async s=>{const r=await api.save(token,id,input,s);if(s.aborted)return;await refresh(s,r.venue.id);setMessage('Listing saved. Current moderation status refreshed.')},true)}}>
      <fieldset disabled={busy}><legend>Venue details</legend>
      {([['name','Venue name',160],['type','Space type',80],['address','Street address',512],['city','City',100]] as const).map(([k,label,max])=><label key={k}>{label}<input value={input[k]} maxLength={max} required onChange={e=>update(k,e.target.value)}/></label>)}
      <label>US state<select value={input.state} required onChange={e=>update('state',e.target.value)}><option value="">Choose state</option>{Object.entries(usStates).map(([code,name])=><option key={code} value={code}>{name} ({code})</option>)}</select></label>
      <label>Description<textarea value={input.description} maxLength={4000} required onChange={e=>update('description',e.target.value)}/></label>
      <label>General maximum capacity<input value={input.capacity} inputMode="numeric" required onChange={e=>update('capacity',e.target.value)}/></label>
      <label>Space<select value={input.indoor?'indoor':'outdoor'} onChange={e=>update('indoor',e.target.value==='indoor')}><option value="indoor">Indoor</option><option value="outdoor">Outdoor</option></select></label>
      <label>Owner claimed USD rate<input inputMode="decimal" value={input.price} required onChange={e=>update('price',e.target.value)}/></label>
      <label>Rate unit<select value={input.pricing} onChange={e=>update('pricing',e.target.value as OwnerInput['pricing'])}><option value="HOUR">Hour</option><option value="DAY">Day</option></select></label>
      <label>Owner claimed discount % (0 if none)<input inputMode="decimal" value={input.discount} required onChange={e=>update('discount',e.target.value)}/></label>
      <h3>Event types (at least one)</h3><div className="owner-options">{events.map(x=><label className="operator-check" key={x}><input type="checkbox" checked={input.eventTypes.includes(x)} onChange={()=>toggle('eventTypes',x)}/>{x}</label>)}</div>
      <h3>Amenities</h3><div className="owner-options">{amenities.map(x=><label className="operator-check" key={x}><input type="checkbox" checked={input.amenities.includes(x)} onChange={()=>toggle('amenities',x)}/>{x}</label>)}</div>
      </fieldset><label className="operator-check"><input type="checkbox" checked={confirmed} onChange={e=>setConfirmed(e.target.checked)} disabled={busy}/>These details are accurate to my knowledge and authorized for review.</label>
      <div className="operator-buttons"><button disabled={busy||!confirmed}>{selected?'Save changes':'Submit for review'}</button><button type="button" disabled={busy} onClick={()=>{setEditing(false);setConfirmed(false);if(selected)setInput(inputFrom(selected.venue));else clearForm()}}>Cancel</button></div></form>
    </section>}
    <section><h2>Consented enquiries</h2><p>Only event requests that are eligible and explicitly shared when loaded. Reload for current consent; no customer identity, contact details, booking, payment or automatic messages.</p>
      <button disabled={busy} onClick={()=>loadLeads(0)}>Load shared enquiries</button>
      {leadLoaded&&!leads.length&&<p>No shared enquiries on this page.</p>}
      {leads.map(l=><article className="owner-lead" key={l.reference}><h3>{rows.find(r=>r.venue.id===l.venueId)?.venue.name??'Venue '+l.venueId}</h3><p>Reference: {l.reference}</p><p>Date: {l.eventDate??'Not supplied'} · Guests: {l.guestCount??'Not supplied'} · Layout: {l.layout??'Unspecified'}</p><p>Outside catering required: {l.outsideCateringRequired?'Yes':'Not specified as required'}</p></article>)}
      {leadLoaded&&<div className="operator-buttons"><button disabled={busy||leadPage===0} onClick={()=>loadLeads(leadPage-1)}>Previous enquiries</button><button disabled={busy||leads.length<25||leadPage>=1000} onClick={()=>loadLeads(leadPage+1)}>Next enquiries</button></div>}
    </section></>}
    <footer>Private owner workspace. Session stays in memory; no automatic retries. No customer contact or booking operations.</footer>
  </main>
}
