import {useEffect,useRef,useState} from 'react'
import {type PublicVenue,type VenueFitFacts, type CatalogueBrief,type CatalogueMatch, draftFitNotes, knownFitConflict, catalogueListingNotes,httpsSource,createAccountEnquiryApi} from './business/account-enquiry'

export type VenueSelection = {venueId:string; brief:CatalogueBrief; confirmationNeeds:string[]; match?:CatalogueMatch}
type Client=ReturnType<typeof createAccountEnquiryApi>

function VenueImage({venue,origin}:{venue:PublicVenue;origin:string}){
  const [failed,setFailed]=useState(false)
  return venue.imagePath && origin===window.location.origin && !failed
    ? <img src={venue.imagePath} alt="" loading="lazy" onError={()=>setFailed(true)}/>
    : <div className="venue-image-placeholder" aria-hidden="true">◇<span>{venue.type}</span></div>
}

function listingConflict(selection:VenueSelection, venue:PublicVenue, facts:VenueFitFacts|null):string|null{
  const b=selection.brief
  if(b.state!==venue.state||(b.city&&b.city.toLowerCase()!==venue.city.toLowerCase())||b.guestCount>venue.capacity||
    (b.event&&!venue.eventTypes.includes(b.event))||(b.space&&(b.space==='indoor')!==venue.indoor)||
    b.amenities?.some(a=>!venue.amenities.includes(a)))return 'Current listing no longer matches your selected filters. Search again.'
  return knownFitConflict({...b,venueId:venue.id,eventDate:''},facts)
}

export function VenueExplorer({client,origin,selection,onInspect,onClose,onChoose,disabled}:{
  client:Client;origin:string;selection:VenueSelection|null;onInspect:(selection:VenueSelection)=>void;onClose:()=>void;onChoose:(selection:VenueSelection,venue:PublicVenue)=>void;disabled:boolean
}){
  const [rows,setRows]=useState<PublicVenue[]>([])
  const [page,setPage]=useState(0)
  const [hasNext,setHasNext]=useState(false)
  const [loading,setLoading]=useState(false)
  const [loaded,setLoaded]=useState(false)
  const [error,setError]=useState('')
  const [detail,setDetail]=useState<{selection:VenueSelection;venue:PublicVenue|null;facts:VenueFitFacts|null;factsUnavailable:boolean;error?:string}>()
  const panel=useRef<HTMLElement>(null)
  const generation=useRef(0)
  useEffect(()=>{
    if(!selection)return
    const id=selection.venueId
    let live=true
    panel.current?.focus()
    void Promise.allSettled([client.publicVenue(id),client.fitFacts(id)]).then(([venue,facts])=>{
      if(!live)return
      const current=venue.status==='fulfilled'?venue.value:null
      setDetail({selection,venue:current,facts:facts.status==='fulfilled'?facts.value:null,factsUnavailable:facts.status==='rejected',error:current?undefined:venue.status==='rejected'?'The venue could not be loaded. Close the details and try again.':'This venue is no longer available in the approved catalogue.'})
    })
    return ()=>{live=false}
  },[client,selection])
  useEffect(()=>()=>{generation.current++},[])
  async function browse(next:number){
    if(loading)return
    const ticket=++generation.current
    setLoading(true);setError('')
    try{
      const response=await client.publicVenues(next)
      if(ticket!==generation.current)return
      setRows(response.content);setPage(next);setHasNext(response.hasNext);setLoaded(true)
    }catch{if(ticket===generation.current){setRows([]);setHasNext(false);setError('Could not load approved venues. Try again.');setLoaded(false)}}
    finally{if(ticket===generation.current)setLoading(false)}
  }
  const current=selection&&detail?.selection===selection?detail:undefined
  const conflict=selection&&current?.venue?listingConflict(selection,current.venue,current.facts):null
  return <section className="venue-explorer" aria-label="Discover venues">
    <div className="explore-heading"><div><div className="eyebrow">DISCOVER SPACES</div><h3>Browse venues across the US</h3><p>Explore approved listings without an account. Prices, discounts and availability still need confirmation.</p></div>
      <button className="button-outline" type="button" disabled={loading} onClick={()=>void browse(0)}>{loading?'Loading…':loaded?'Refresh venues':'Browse venues'}</button></div>
    {error&&<p role="alert">{error}</p>}
    {loaded&&!rows.length&&<p role="status">No approved venues are available on this page.</p>}
    {rows.length>0&&<div className="venue-browse-grid">{rows.map(v=><article className="venue-browse-card" key={v.id}>
      <VenueImage venue={v} origin={origin}/><div className="venue-browse-content"><h4>{v.name}</h4><p>{v.city}, {v.state} · {v.indoor?'Indoor':'Outdoor'}</p><p>Listed maximum: {v.capacity} guests</p><button className="button-outline" type="button" onClick={()=>onInspect({venueId:v.id,brief:{city:v.city,state:v.state,guestCount:0,layout:'UNSPECIFIED',outsideCateringRequired:false},confirmationNeeds:[]})}>View {v.name}</button></div>
    </article>)}</div>}
    {loaded&&(page>0||hasNext)&&<div className="venue-pagination"><button className="button-outline" disabled={loading||page===0} onClick={()=>void browse(page-1)}>Previous</button><span>Page {page+1}</span><button className="button-outline" disabled={loading||!hasNext||page>=100} onClick={()=>void browse(page+1)}>Next</button></div>}
    {selection&&<section ref={panel} tabIndex={-1} className="venue-detail" aria-label="Venue details">
      <button className="button-outline" type="button" onClick={onClose}>Close venue details</button>
      {!current&&<p role="status">Loading current venue details…</p>}
      {current?.error&&<p role="alert">{current.error}</p>}
      {current?.venue&&<><VenueImage key={current.venue.id} venue={current.venue} origin={origin}/>
        <div className="eyebrow">APPROVED CATALOGUE LISTING</div><h3>{current.venue.name}</h3><p>{current.venue.address} · {current.venue.city}, {current.venue.state}</p>
        <p>{current.venue.type} · {current.venue.indoor?'Indoor':'Outdoor'} · listed general maximum {current.venue.capacity} guests</p>
        <p>{current.venue.description}</p><h4>Listed amenities</h4><p>{current.venue.amenities.join(' · ')||'Not listed'}</p>
        <h4>Listed event types</h4><p>{current.venue.eventTypes.join(' · ')||'Not listed'}</p>
        {selection.match&&<><h4>Why this appeared in your shortlist</h4><ul>{catalogueListingNotes(selection.match).map(n=><li key={n}>{n}</li>)}</ul><p>Snapshot from the earlier search; review current details below before continuing.</p></>}
        <h4>Capacity and catering</h4>
        {current.facts&&<ul>{current.facts.banquetCapacity!=null&&<li>Published banquet capacity: {current.facts.banquetCapacity} guests</li>}{current.facts.standingCapacity!=null&&<li>Published standing capacity: {current.facts.standingCapacity} guests</li>}
          <li>{current.facts.outsideCateringPolicy==='ALLOWED'?'Outside catering permitted subject to published conditions.':current.facts.outsideCateringPolicy==='NOT_ALLOWED'?'Outside catering not permitted.':'Outside catering policy unconfirmed.'}</li>{current.facts.cateringConditions&&<li>{current.facts.cateringConditions}</li>}</ul>}
        <ul>{draftFitNotes(selection.brief,current.facts).map(n=><li key={n}>{n}</li>)}</ul>
        {current.factsUnavailable&&<p role="status">Current fit evidence could not be loaded.</p>}
        {current.facts&&<><p>Evidence reviewed {current.facts.reviewedOn}.</p>{[current.facts.capacitySourceUrl,current.facts.cateringSourceUrl].filter((u):u is string=>!!httpsSource(u)).map((u,i)=><p key={i}><a href={httpsSource(u)!} rel="noreferrer" target="_blank">{i===0?'View published source':'View additional source'}</a></p>)}</>}
        {!!selection.confirmationNeeds.length&&<aside className="confirmation-needs"><b>Ask the venue</b><ul>{selection.confirmationNeeds.map(n=><li key={n}>{n}</li>)}</ul><p>These needs are not verified and are not saved or shared in this version.</p></aside>}
        <p>Final total, discounts and dates are not confirmed. No reservation or payment.</p>
        {conflict&&<p role="alert">{conflict}</p>}
        <button className="button-primary" type="button" disabled={disabled||!!conflict} onClick={()=>onChoose(selection,current.venue!)}>Prepare private enquiry</button>
      </>}
    </section>}
  </section>
}
