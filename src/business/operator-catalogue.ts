import { dollarsInput, usdCents, MAX_USD_CENTS } from './us-market.ts'
import { hostedPilotOrigin } from './api-origin.ts'
import { AccountApiError } from './account-enquiry.ts'

const uuid = (s: unknown): s is string => typeof s === 'string' && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(s)
export type Listing = {ownerProfileId:string; verifiedRecipientId:string|null; name:string; address:string; city:string; state:string; country?:string|null; generalCapacity:number; updatedAt:string}
export type Fit = {banquetCapacity:number|null; standingCapacity:number|null; capacitySourceUrl:string|null; outsideCateringPolicy:'ALLOWED'|'NOT_ALLOWED'|null; cateringSourceUrl:string|null; cateringConditions:string|null; reviewedOn:string}
export type Floor = {minimumTotalUsdCents:number; currency:'USD'; sourceUrl:string; reviewedOn:string}
export type Snapshot = {listing:Listing; revision:string|null; facts:Fit|null} | {listing:Listing; revision:string|null; floor:Floor|null}
export type EvidenceKind = 'fit-facts'|'budget-floor'
export type VenueRow = {id:string;name:string;city:string;status:string}
export type ReviewInput = {banquet:string;standing:string;capacitySource:string;policy:string;cateringSource:string;conditions:string;minimum:string;budgetSource:string;date:string}
export const emptyReview = (): ReviewInput => ({banquet:'',standing:'',capacitySource:'',policy:'',cateringSource:'',conditions:'',minimum:'',budgetSource:'',date:''})

export function operatorOrigin(configured:string|undefined, current:string):string|null {
  const origin=hostedPilotOrigin(configured)
  return origin && origin===current ? origin : null
}
export function publicSource(value:string):string|null {
  if (!value || value.length>2048) return null
  try { const u=new URL(value); return u.protocol==='https:' && !u.username && !u.password && !u.search ? value : null } catch { return null }
}
const invalid=()=>{throw new AccountApiError(400)}
function whole(value:string,max:number,optional=false):number|null {
  if (!value && optional) return null
  if (!/^\d{1,10}$/.test(value)) return invalid()
  const n=Number(value)
  if (!Number.isSafeInteger(n)||n<1||n>max) return invalid()
  return n
}
function listingValid(l:Listing):boolean{
  return !!l && uuid(l.ownerProfileId) && (l.verifiedRecipientId===null||uuid(l.verifiedRecipientId)) &&
    [l.name,l.address,l.city,l.state,l.updatedAt].every(s=>typeof s==='string'&&s.length>0) &&
    Number.isSafeInteger(l.generalCapacity)&&l.generalCapacity>0
}
const optionalText=(v:unknown)=>v===null||typeof v==='string'
const optionalPositive=(v:unknown)=>v===null||(typeof v==='number'&&Number.isSafeInteger(v)&&v>0)
const dateText=(v:unknown)=>typeof v==='string'&&/^\d{4}-\d{2}-\d{2}$/.test(v)
function snapshotValid(kind:EvidenceKind,s:Snapshot):boolean{
  if (!s||!listingValid(s.listing)||(s.revision!==null&&!uuid(s.revision)))return false
  if(kind==='fit-facts'&&'facts' in s){
    const f=s.facts
    return f===null?s.revision===null:!!f&&s.revision!==null&&optionalPositive(f.banquetCapacity)&&optionalPositive(f.standingCapacity)&&optionalText(f.capacitySourceUrl)&&
      (f.outsideCateringPolicy===null||f.outsideCateringPolicy==='ALLOWED'||f.outsideCateringPolicy==='NOT_ALLOWED')&&optionalText(f.cateringSourceUrl)&&optionalText(f.cateringConditions)&&dateText(f.reviewedOn)
  }
  if(kind==='budget-floor'&&'floor' in s){
    const f=s.floor
    return f===null?s.revision===null:!!f&&s.revision!==null&&f.currency==='USD'&&optionalPositive(f.minimumTotalUsdCents)&&f.minimumTotalUsdCents!=null&&f.minimumTotalUsdCents<=MAX_USD_CENTS&&typeof f.sourceUrl==='string'&&dateText(f.reviewedOn)
  }
  return false
}
export function inputsFrom(s:Snapshot):ReviewInput{
  const i=emptyReview()
  if ('facts' in s && s.facts) {
    const f=s.facts
    return {...i,banquet:f.banquetCapacity==null?'':String(f.banquetCapacity),standing:f.standingCapacity==null?'':String(f.standingCapacity),capacitySource:f.capacitySourceUrl??'',policy:f.outsideCateringPolicy??'',cateringSource:f.cateringSourceUrl??'',conditions:f.cateringConditions??'',date:f.reviewedOn}
  }
  if ('floor' in s && s.floor) return {...i,minimum:dollarsInput(s.floor.minimumTotalUsdCents),budgetSource:s.floor.sourceUrl,date:s.floor.reviewedOn}
  return i
}
export function evidencePayload(kind:EvidenceKind,s:Snapshot,i:ReviewInput,confirmed:boolean,withdraw:boolean){
  if (!confirmed||!snapshotValid(kind,s)||(!withdraw&&!s.listing.verifiedRecipientId)|| (withdraw&&!s.revision)) return invalid()
  const base={expectedListing:s.listing,expectedRevision:s.revision,independentlyReviewed:true,withdraw}
  if (withdraw) return kind==='fit-facts'?{...base,facts:null}:{...base,floor:null}
  if (!/^\d{4}-\d{2}-\d{2}$/.test(i.date)) return invalid()
  if (kind==='budget-floor'){
    const minimum=usdCents(i.minimum),source=publicSource(i.budgetSource.trim())
    if (!source || minimum===null || s.listing.country!=='US') return invalid()
    return {...base,floor:{minimumTotalUsdCents:minimum,currency:'USD',sourceUrl:source,reviewedOn:i.date}}
  }
  const banquet=whole(i.banquet,s.listing.generalCapacity,true),standing=whole(i.standing,s.listing.generalCapacity,true)
  const policy=i.policy===''?null:i.policy
  if (policy!==null&&policy!=='ALLOWED'&&policy!=='NOT_ALLOWED') return invalid()
  const capacitySource=i.capacitySource.trim(),cateringSource=i.cateringSource.trim(),conditions=i.conditions.trim()
  if ((banquet===null&&standing===null&&!policy) ||
    ((banquet!==null||standing!==null)?!publicSource(capacitySource):!!capacitySource) ||
    (policy?!publicSource(cateringSource):!!cateringSource) ||
    (conditions&&(policy!=='ALLOWED'||conditions.length>600))) return invalid()
  return {...base,facts:{banquetCapacity:banquet,standingCapacity:standing,capacitySourceUrl:capacitySource||null,outsideCateringPolicy:policy,cateringSourceUrl:cateringSource||null,cateringConditions:conditions||null,reviewedOn:i.date}}
}

export function createOperatorApi(configured:string,current:string,request=globalThis.fetch){
  const origin=operatorOrigin(configured,current)
  if (!origin) throw new AccountApiError(400)
  async function call(path:string,method:string,token:string|null,body:unknown,signal?:AbortSignal){
    const headers=new Headers()
    if(token) headers.set('Authorization','Bearer '+token)
    if(body!==null)headers.set('Content-Type','application/json')
    const response=await request(origin+'/api/v1'+path,{method,headers,body:body===null?undefined:JSON.stringify(body),signal,credentials:'omit',cache:'no-store',redirect:'error',referrerPolicy:'no-referrer'})
    if(!response.ok)throw new AccountApiError(response.status)
    return response.json()
  }
  function path(id:string,kind:EvidenceKind){if(!uuid(id)||!['fit-facts','budget-floor'].includes(kind))return invalid();return '/admin/venues/'+id+'/'+kind}
  return {
    async login(email:string,password:string,signal?:AbortSignal):Promise<string>{
      if(!email.trim()||email.length>320||!password||password.length>72)return invalid()
      const r=await call('/auth/login','POST',null,{email:email.trim(),password},signal)
      if(r?.user?.role!=='ADMIN')throw new AccountApiError(403)
      if(typeof r.accessToken!=='string'||!r.accessToken)throw new AccountApiError(502)
      return r.accessToken
    },
    async list(token:string,page:number,signal?:AbortSignal):Promise<{rows:VenueRow[];hasNext:boolean}>{
      if(!token||!Number.isSafeInteger(page)||page<0||page>1000)return invalid()
      const r=await call('/admin/venues?status=APPROVED&size=20&page='+page,'GET',token,null,signal)
      if(!r||!Array.isArray(r.content)||r.content.length>20||typeof r.hasNext!=='boolean'||r.page!==page||
        r.content.some((x:{venue?:VenueRow;status?:string})=>!x||!x.venue||!uuid(x.venue.id)||typeof x.venue.name!=='string'||typeof x.venue.city!=='string'||x.status!=='APPROVED'))throw new AccountApiError(502)
      return {rows:r.content.map((x:{venue:VenueRow;status:string})=>({id:x.venue.id,name:x.venue.name,city:x.venue.city,status:x.status})),hasNext:r.hasNext}
    },
    async inspect(token:string,id:string,kind:EvidenceKind,signal?:AbortSignal):Promise<Snapshot>{
      if(!token)return invalid()
      const s=await call(path(id,kind),'GET',token,null,signal)
      if(!snapshotValid(kind,s))throw new AccountApiError(502)
      return s
    },
    async update(token:string,id:string,kind:EvidenceKind,s:Snapshot,i:ReviewInput,confirmed:boolean,withdraw:boolean,signal?:AbortSignal):Promise<Snapshot>{
      if(!token)return invalid()
      const result=await call(path(id,kind),'PUT',token,evidencePayload(kind,s,i,confirmed,withdraw),signal)
      if(!snapshotValid(kind,result))throw new AccountApiError(502)
      return result
    }
  }
}
