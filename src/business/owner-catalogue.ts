import { AccountApiError } from './account-enquiry.ts'
import { operatorOrigin } from './operator-catalogue.ts'
import { isUsState } from './us-market.ts'

export const events=['Birthday','Wedding','Baby Shower','Corporate Event','Engagement','Private Party','Photoshoot','Workshop'] as const
export const amenities=['Parking','Kitchen','Wi-Fi','Pool','Wheelchair access','Outdoor space','Air conditioning','Tables & chairs','Sound system','Pet friendly','Near airport'] as const
const uuid=(v:unknown):v is string=>typeof v==='string'&&/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(v)
const invalid=()=>{throw new AccountApiError(400)}
type Pricing='HOUR'|'DAY'
export type OwnerInput={name:string;type:string;address:string;city:string;state:string;description:string;pricing:Pricing;price:string;discount:string;capacity:string;indoor:boolean;eventTypes:string[];amenities:string[]}
export type OwnerVenue={id:string;name:string;type:string;address:string;city:string;state:string;description:string;country:string|null;pricing:Pricing;price:number;discount:number;capacity:number;indoor:boolean;eventTypes:string[];amenities:string[];images:{altText:string;displayOrder:number}[]}
export type OwnerRow={venue:OwnerVenue;status:'PENDING'|'APPROVED'|'REJECTED';rejectionReason:string|null}
export type Lead={reference:string;venueId:string;eventDate:string|null;guestCount:number|null;layout:string|null;outsideCateringRequired:boolean}
export const emptyOwnerInput=():OwnerInput=>({name:'',type:'',address:'',city:'',state:'',description:'',pricing:'HOUR',price:'',discount:'0',capacity:'',indoor:true,eventTypes:[],amenities:[]})
export function inputFrom(v:OwnerVenue):OwnerInput{
  return {name:v.name,type:v.type,address:v.address,city:v.city,state:v.state,description:v.description,pricing:v.pricing,price:String(v.price),discount:String(v.discount),capacity:String(v.capacity),indoor:v.indoor,eventTypes:[...v.eventTypes],amenities:[...v.amenities]}
}
const validText=(s:unknown,max:number):s is string=>typeof s==='string'&&s.trim().length>0&&s.length<=max
const labels=(v:unknown,allowed:readonly string[],min=0):v is string[]=>Array.isArray(v)&&v.length>=min&&v.length<=allowed.length&&new Set(v).size===v.length&&v.every(x=>allowed.includes(x))
function amount(v:string,min:number,max:number){
  if(!/^\d{1,10}(?:\.\d{1,2})?$/.test(v))return invalid()
  const n=Number(v);if(n<min||n>max)return invalid();return n
}
export function ownerPayload(i:OwnerInput){
  const {name,type,address,city,description,state,pricing,indoor,eventTypes,amenities:features}=i
  if(!validText(name,160)||!validText(type,80)||!validText(address,512)||!validText(city,100)||!validText(description,4000)||!isUsState(state)||!['HOUR','DAY'].includes(pricing)||typeof indoor!=='boolean'||!labels(eventTypes,events,1)||!labels(features,amenities)||!/^\d{1,10}$/.test(i.capacity))return invalid()
  const capacity=Number(i.capacity)
  if(!Number.isSafeInteger(capacity)||capacity<1||capacity>2147483647)return invalid()
  return {name:name.trim(),type:type.trim(),address:address.trim(),city:city.trim(),description:description.trim(),state,country:'US',pricing,price:amount(i.price,0.01,9999999999.99),discount:amount(i.discount,0,100),capacity,indoor,eventTypes,amenities:features}
}
function row(r:OwnerRow):OwnerRow{
  const v=r?.venue
  if(!v||!uuid(v.id)||!['PENDING','APPROVED','REJECTED'].includes(r.status)||![null,'string'].includes(r.rejectionReason===null?null:typeof r.rejectionReason)||!validText(v.name,160)||!validText(v.type,80)||!validText(v.address,512)||!validText(v.city,100)||!validText(v.state,2)||!validText(v.description,4000)||!(v.country===null||v.country==='US')||(v.country==='US'&&!isUsState(v.state))||typeof v.indoor!=='boolean'||!Number.isSafeInteger(v.capacity)||v.capacity<1||!Number.isFinite(v.price)||!Number.isFinite(v.discount)||!['HOUR','DAY'].includes(v.pricing)||!labels(v.eventTypes,events,v.country==='US'?1:0)||!labels(v.amenities,amenities)||!Array.isArray(v.images)||v.images.length>10||v.images.some(x=>!validText(x.altText,255)||!Number.isSafeInteger(x.displayOrder)))throw new AccountApiError(502)
  // Return only fields the UI uses; no external image URLs, estimates or verification flags.
  return {status:r.status,rejectionReason:r.rejectionReason,venue:{id:v.id,name:v.name,type:v.type,address:v.address,city:v.city,state:v.state,description:v.description,country:v.country,pricing:v.pricing,price:v.price,discount:v.discount,capacity:v.capacity,indoor:v.indoor,eventTypes:v.eventTypes,amenities:v.amenities,images:v.images.map(x=>({altText:x.altText,displayOrder:x.displayOrder}))}}
}
export function createOwnerApi(configured:string,current:string,request=globalThis.fetch){
  const origin=operatorOrigin(configured,current);if(!origin)return invalid()
  async function call(path:string,method:string,token:string|null,body:unknown,signal?:AbortSignal){
    const headers=new Headers()
    if(token)headers.set('Authorization','Bearer '+token)
    const multipart=body instanceof FormData
    if(body!==null&&!multipart)headers.set('Content-Type','application/json')
    const res=await request(origin+'/api/v1'+path,{method,headers,body:body===null?undefined:multipart?body:JSON.stringify(body),signal,credentials: import.meta.env?.VITE_CODESPACE_TEST === '1' && globalThis.location?.origin === origin ? 'same-origin' : 'omit',cache:'no-store',redirect:'error',referrerPolicy:'no-referrer'})
    if(!res.ok)throw new AccountApiError(res.status)
    return res.json()
  }
  const path=(id:string)=>{if(!uuid(id))return invalid();return '/owner/venues/'+id}
  return {
    async login(email:string,password:string,signal?:AbortSignal){
      if(!validText(email,320)||!validText(password,72))return invalid()
      const r=await call('/auth/login','POST',null,{email:email.trim(),password},signal)
      if(r?.user?.role!=='OWNER')throw new AccountApiError(403)
      if(typeof r.accessToken!=='string'||!r.accessToken)throw new AccountApiError(502)
      const me=await call('/auth/me','GET',r.accessToken,null,signal)
      if(me?.role!=='OWNER'||me.id!==r.user.id||!uuid(me.id))throw new AccountApiError(403)
      return r.accessToken as string
    },
    async list(token:string,signal?:AbortSignal):Promise<OwnerRow[]>{
      if(!token)return invalid()
      const r=await call('/owner/venues','GET',token,null,signal)
      if(!Array.isArray(r))throw new AccountApiError(502)
      return r.map(row)
    },
    async save(token:string,id:string|null,i:OwnerInput,signal?:AbortSignal){
      if(!token)return invalid()
      return row(await call(id?path(id):'/owner/venues',id?'PUT':'POST',token,ownerPayload(i),signal))
    },
    async resubmit(token:string,id:string,signal?:AbortSignal){
      if(!token)return invalid()
      return row(await call(path(id)+'/resubmit','POST',token,null,signal))
    },
    async upload(token:string,id:string,file:File,alt:string,signal?:AbortSignal){
      if(!token||!validText(alt,255)||!['image/png','image/jpeg','image/webp'].includes(file.type)||file.size<1||file.size>5*1024*1024)return invalid()
      const f=new FormData();f.set('file',file);f.set('altText',alt.trim())
      await call(path(id)+'/images','POST',token,f,signal)
    },
    async leads(token:string,page:number,signal?:AbortSignal):Promise<Lead[]>{
      if(!token||!Number.isSafeInteger(page)||page<0||page>1000)return invalid()
      const r=await call('/owner/enquiry-reviews?size=25&page='+page,'GET',token,null,signal)
      if(!Array.isArray(r)||r.length>25||r.some(x=>!uuid(x.reference)||!uuid(x.venueId)||(x.eventDate!==null&&!/^\d{4}-\d{2}-\d{2}$/.test(x.eventDate))||(x.guestCount!==null&&(!Number.isSafeInteger(x.guestCount)||x.guestCount<1))||!(x.layout===null||['BANQUET','STANDING','UNSPECIFIED'].includes(x.layout))||typeof x.outsideCateringRequired!=='boolean'))throw new AccountApiError(502)
      return r.map(({reference,venueId,eventDate,guestCount,layout,outsideCateringRequired})=>({reference,venueId,eventDate,guestCount,layout,outsideCateringRequired}))
    }
  }
}
