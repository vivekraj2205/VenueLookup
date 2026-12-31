import { isUsState, formatUsdCents, MAX_USD_CENTS, type UsState } from './us-market.ts'
import { catalogueAmenities, catalogueEvents } from './catalogue-brief.ts'

export const confirmationLabels = ['food or refreshments','DJ or live music','games or activities','event date or date range','event duration','decor or venue style','discount or promotional terms','A/V equipment or projector'] as const
export function validConfirmationNeeds(value: unknown): value is string[] {
  return Array.isArray(value) && value.length <= confirmationLabels.length &&
    new Set(value).size === value.length && value.every(label => confirmationLabels.some(allowed => label === allowed))
}
export type EnquiryLayout = 'UNSPECIFIED' | 'STANDING' | 'BANQUET'
export type AccountDraftInput = {
  venueId: string
  eventDate: string
  guestCount: number
  layout: EnquiryLayout
  outsideCateringRequired: boolean
  confirmationNeeds?: string[]
}
export type AccountDraft = AccountDraftInput & { reference: string }
export type AccountReview = {
  reference: string; draftReference: string | null; venueId: string | null
  eventDate: string | null; guestCount: number | null; layout: EnquiryLayout | null
  confirmationNeeds?: string[]; outsideCateringRequired: boolean | null; status: 'PENDING_REVIEW' | 'CHECKED' | 'NEEDS_CONFIRMATION' | 'WITHDRAWN'
  createdAt: string; withdrawnAt: string | null; reviewedAt: string | null
}
export function reviewStatusText(status: AccountReview['status']): string {
  switch (status) {
    case 'PENDING_REVIEW': return 'Pending internal review'
    case 'CHECKED': return 'Published fit checked by the platform'
    case 'NEEDS_CONFIRMATION': return 'More venue details need confirmation'
    case 'WITHDRAWN': return 'Review withdrawn'
  }
}
export type OwnerRecipient = { verificationId: string; venueName: string; businessName: string; sharedAt: string | null }
export type AccountVenue = { id: string; name: string; city: string; capacity: number; country?: string | null }

const isUuid = (id: string) => /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i.test(id)

// Public US browsing uses only descriptive listing fields, never legacy rates,
// discounts, owner verification flags or externally hosted images.
export type PublicVenue = { id: string; name: string; city: string; state: UsState; country: 'US'; capacity: number; type: string; address: string; description: string; indoor: boolean; amenities: string[]; eventTypes: string[]; imagePath: string | null }
export function publicVenue(raw: unknown, expectedId?: string): PublicVenue {
  const v = raw as Record<string, unknown> | null
  const bounded = (x: unknown, max: number): x is string => typeof x === 'string' && x.length <= max
  if (!v || typeof v.id !== 'string' || !isUuid(v.id) || (expectedId && v.id!==expectedId) || v.country!=='US' ||
      typeof v.state!=='string' || !isUsState(v.state) || !bounded(v.name,240) || !v.name.trim() || !bounded(v.city,100) || !v.city.trim() ||
      !bounded(v.address,500) || !bounded(v.type,120) || !bounded(v.description,10000) || typeof v.indoor!=='boolean' ||
      typeof v.capacity!=='number' || !Number.isSafeInteger(v.capacity) || v.capacity<1 ||
      !Array.isArray(v.amenities) || v.amenities.length>30 || !v.amenities.every(x=>bounded(x,100)) ||
      !Array.isArray(v.eventTypes) || v.eventTypes.length>30 || !v.eventTypes.every(x=>bounded(x,100))) throw new AccountApiError(502)
  const imagePath = typeof v.image==='string' && /^\/api\/v1\/images\/[a-f0-9-]{36}\.(?:png|jpg|jpeg|webp)$/i.test(v.image) ? v.image : null
  return {id:v.id,name:v.name,city:v.city,state:v.state,country:'US',capacity:v.capacity,type:v.type,address:v.address,description:v.description,indoor:v.indoor,amenities:v.amenities,eventTypes:v.eventTypes,imagePath}
}

export { accountApiOrigin, hostedPilotOrigin } from './api-origin.ts'

export type VenueFitFacts = {
  banquetCapacity: number | null
  standingCapacity: number | null
  capacitySourceUrl: string | null
  outsideCateringPolicy: 'ALLOWED' | 'NOT_ALLOWED' | null
  cateringSourceUrl: string | null
  cateringConditions?: string | null
  reviewedOn: string
}

export function knownFitConflict(draft: AccountDraftInput, facts: VenueFitFacts | null): string | null {
  const limit = draft.layout === 'BANQUET' ? facts?.banquetCapacity
    : draft.layout === 'STANDING' ? facts?.standingCapacity : null
  if (limit != null && draft.guestCount > limit) {
    return `Published ${draft.layout === 'BANQUET' ? 'banquet' : 'standing'} capacity is ${limit}; you entered ${draft.guestCount} guests.`
  }
  if (draft.outsideCateringRequired && facts?.outsideCateringPolicy === 'NOT_ALLOWED') {
    return 'The published policy does not allow outside catering.'
  }
  return null
}

export function draftFitNotes(
  draft: Pick<AccountDraftInput, 'layout' | 'outsideCateringRequired'> & {guestCount?: number},
  facts: VenueFitFacts | null = null,
): string[] {
  const notes: string[] = []
  const capacityNote = (label: string, limit?: number | null) => limit == null
    ? `${label} capacity is unconfirmed.`
    : `Published ${label.toLowerCase()} capacity: ${limit}.` +
      (draft.guestCount != null && draft.guestCount > limit ? ' This draft exceeds that limit.' : '')
  if (draft.layout === 'BANQUET') notes.push(capacityNote('Banquet seating', facts?.banquetCapacity))
  if (draft.layout === 'STANDING') notes.push(capacityNote('Standing', facts?.standingCapacity))
  if (draft.layout === 'UNSPECIFIED') notes.push('Capacity by layout is unconfirmed.')
  if (draft.outsideCateringRequired) {
    if (facts?.outsideCateringPolicy === 'ALLOWED') {
      notes.push('The published policy permits outside catering. Check the venue’s conditions.')
      if (facts.cateringConditions) notes.push(facts.cateringConditions)
    }
    else if (facts?.outsideCateringPolicy === 'NOT_ALLOWED') notes.push('The published policy does not allow outside catering. This draft does not meet that requirement.')
    else notes.push('Outside catering is unconfirmed.')
  }
  notes.push('Availability is unconfirmed. No reservation has been made.')
  return notes
}

export function httpsSource(value?: string | null): string | null {
  if (!value) return null
  try {
    const url = new URL(value)
    return url.protocol === 'https:' && !url.username && !url.password ? url.href : null
  } catch {
    return null
  }
}

export type CatalogueBrief = { city: string; state?: UsState; event?: string; space?: '' | 'indoor' | 'outdoor'; amenities?: string[]; budgetUsdCents?: number; eventDateHint?: string } & Pick<AccountDraftInput, 'guestCount' | 'layout' | 'outsideCateringRequired'>
export type CatalogueMatch = {
  venueId: string; name: string; city: string; state: string; country?: string | null; generalCapacity: number
  facts: VenueFitFacts | null; needsConfirmation: boolean
  matchedEvent?: string | null; matchedSpace?: string | null; matchedAmenities?: string[]
  budgetLimitUsdCents?: number | null; budgetFloor?: { minimumTotalUsdCents: number; currency: 'USD'; sourceUrl: string; reviewedOn: string } | null
}

export type CatalogueCandidate = { match: CatalogueMatch; relevanceText: string; embedding?: unknown }
export const CATALOGUE_CANDIDATE_LIMIT = 90
export type CatalogueCandidatePool = { candidates: CatalogueCandidate[]; truncated: boolean }

function validBudgetFloor(floor: NonNullable<CatalogueMatch['budgetFloor']>): boolean {
  if (!floor || floor.currency!=='USD' || !Number.isSafeInteger(floor.minimumTotalUsdCents) ||
      floor.minimumTotalUsdCents < 1 || floor.minimumTotalUsdCents > MAX_USD_CENTS ||
      typeof floor.sourceUrl !== 'string' || !httpsSource(floor.sourceUrl) ||
      typeof floor.reviewedOn !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(floor.reviewedOn)) return false
  try { return !new URL(floor.sourceUrl).search } catch { return false }
}

function checkCatalogueMatch(brief: CatalogueBrief, row: CatalogueMatch): boolean {
  return !!row && typeof row.venueId === 'string' && isUuid(row.venueId) &&
    typeof row.city === 'string' && (!brief.city.trim() || row.city.toLowerCase() === brief.city.trim().toLowerCase()) &&
    (brief.state ? row.country==='US' && row.state===brief.state : row.country==null) &&
    typeof row.name === 'string' && typeof row.state === 'string' &&
    Number.isSafeInteger(row.generalCapacity) && row.generalCapacity >= brief.guestCount &&
    typeof row.needsConfirmation === 'boolean' && !knownFitConflict({
      ...brief, venueId: row.venueId, eventDate: '',
    }, row.facts) &&
    (brief.budgetUsdCents === undefined ? row.budgetLimitUsdCents == null : row.budgetLimitUsdCents === brief.budgetUsdCents) &&
    (row.budgetFloor == null || (validBudgetFloor(row.budgetFloor) &&
      (brief.budgetUsdCents === undefined || row.budgetFloor.minimumTotalUsdCents <= brief.budgetUsdCents))) &&
    (!brief.event || row.matchedEvent === brief.event) &&
    (!brief.space || row.matchedSpace === brief.space) &&
    (!brief.amenities?.length || (Array.isArray(row.matchedAmenities) && brief.amenities.every(item => row.matchedAmenities!.includes(item))))
}

export function catalogueSearchParams(brief: CatalogueBrief): URLSearchParams {
  const city = brief.city.trim()
  if ((!brief.state && !city) || (brief.state!==undefined&&!isUsState(brief.state)) || city.length > 100 || !Number.isSafeInteger(brief.guestCount) ||
      brief.guestCount < 1 || brief.guestCount > 10000 ||
      !['UNSPECIFIED', 'BANQUET', 'STANDING'].includes(brief.layout) ||
      (brief.budgetUsdCents !== undefined && (!brief.state || !Number.isSafeInteger(brief.budgetUsdCents) || brief.budgetUsdCents < 1 || brief.budgetUsdCents > MAX_USD_CENTS)) ||
      (brief.event && !catalogueEvents.some(event => event === brief.event)) ||
      (brief.space && !['indoor', 'outdoor'].includes(brief.space)) ||
      (brief.amenities && (brief.amenities.length > 11 || brief.amenities.some(item => !catalogueAmenities.some(amenity => amenity === item))))) throw new AccountApiError(400)
  const params = new URLSearchParams({
    city, guestCount: String(brief.guestCount), layout: brief.layout,
    outsideCateringRequired: String(brief.outsideCateringRequired),
  })
  if (brief.state) params.set('state',brief.state)
  if (brief.budgetUsdCents !== undefined) params.set('budgetUsdCents',String(brief.budgetUsdCents))
  if (brief.event) params.set('event', brief.event)
  if (brief.space) params.set('space', brief.space)
  for (const item of new Set(brief.amenities ?? [])) params.append('amenities', item)
  return params
}

export function catalogueListingNotes(row: CatalogueMatch): string[] {
  return [
    `Catalogue location: ${row.city}, ${row.state}. Listed general maximum: ${row.generalCapacity} (not layout-specific).`,
    ...(row.matchedEvent ? [`Listed for: ${row.matchedEvent}.`] : []),
    ...(row.matchedSpace ? [`Listed setting: ${row.matchedSpace}.`] : []),
    ...(row.matchedAmenities?.length ? [`Listed amenities: ${row.matchedAmenities.join(', ')}.`] : []),
    ...(row.budgetFloor ? [
      `Reviewed minimum spend: ${formatUsdCents(row.budgetFloor.minimumTotalUsdCents)} (lower bound only, not an all-in quote).`,
      ...(row.budgetLimitUsdCents != null ? ['This minimum does not exceed your budget, but the final cost may exceed it.'] : []),
    ] : row.budgetLimitUsdCents != null ? ['No current reviewed USD minimum; budget fit is unknown.'] : []),
    'Listing attributes are not independently verified. Total price and availability must be confirmed with the venue.',
  ]
}

export class AccountApiError extends Error {
  readonly status: number

  constructor(status: number) {
    super('VenueLookup API request failed')
    this.status = status
  }
}

export function createAccountEnquiryApi(origin: string, request = globalThis.fetch) {
  async function call(path: string, init: RequestInit = {}, token?: string) {
    const headers = new Headers(init.headers)
    if (init.body) headers.set('Content-Type', 'application/json')
    if (token) headers.set('Authorization', `Bearer ${token}`)
    return request(`${origin}/api/v1${path}`, {
      ...init, headers, credentials: import.meta.env?.VITE_CODESPACE_TEST === '1' && globalThis.location?.origin === origin ? 'same-origin' : 'omit', cache: 'no-store', redirect: 'error',
    })
  }

  function requireOk(response: Response) {
    if (!response.ok) throw new AccountApiError(response.status)
  }

  async function customerToken(response: Response): Promise<string> {
    requireOk(response)
    const auth = await response.json()
    if (auth.user?.role !== 'CUSTOMER') throw new AccountApiError(403)
    if (typeof auth.accessToken !== 'string' || !auth.accessToken) throw new AccountApiError(502)
    return auth.accessToken
  }

  return {
    async register(email: string, password: string, displayName: string, consent: boolean, invitationCode: string): Promise<string> {
      if (!consent || !/^[a-f0-9]{64}$/.test(invitationCode) || !email.trim() || email.length > 320 || !displayName.trim() || displayName.length > 120 ||
          password.length < 12 || new TextEncoder().encode(password).length > 72) throw new AccountApiError(400)
      return customerToken(await call('/auth/register', { method: 'POST', body: JSON.stringify({
        email: email.trim(), password, displayName: displayName.trim(), role: 'CUSTOMER', invitationCode,
      }) }))
    },
    async recover(code: string, newPassword: string): Promise<void> {
      if (!/^[a-f0-9]{64}$/.test(code) || newPassword.length < 12 ||
          new TextEncoder().encode(newPassword).length > 72) throw new AccountApiError(400)
      requireOk(await call('/auth/recover', { method: 'POST', body: JSON.stringify({ code, newPassword }) }))
    },
    async shortlist(brief: CatalogueBrief): Promise<CatalogueMatch[]> {
      const response = await call(`/venues/shortlist?${catalogueSearchParams(brief)}`)
      requireOk(response)
      const rows = await response.json() as CatalogueMatch[]
      // An older backend may silently ignore newly added criteria; never describe such a row as a match.
      if (!Array.isArray(rows) || rows.length > 5 || rows.some(row => !checkCatalogueMatch(brief, row)) ||
        new Set(rows.map(row => row.venueId)).size !== rows.length) {
        throw new AccountApiError(502)
      }
      return rows
    },
    async candidates(brief: CatalogueBrief): Promise<CatalogueCandidatePool> {
      const response = await call(`/venues/shortlist/candidates?${catalogueSearchParams(brief)}`)
      requireOk(response)
      const data = await response.json() as CatalogueCandidatePool
      if (!data || !Array.isArray(data.candidates) || data.candidates.length > CATALOGUE_CANDIDATE_LIMIT ||
        typeof data.truncated !== 'boolean' || (data.truncated && data.candidates.length !== CATALOGUE_CANDIDATE_LIMIT) ||
        data.candidates.some(candidate => !candidate || !checkCatalogueMatch(brief, candidate.match) ||
          typeof candidate.relevanceText !== 'string' || candidate.relevanceText.length > 2162) ||
        new Set(data.candidates.map(candidate => candidate.match.venueId)).size !== data.candidates.length) {
        throw new AccountApiError(502)
      }
      return data
    },
    async login(email: string, password: string): Promise<string> {
      const response = await call('/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) })
      return customerToken(response)
    },
    async publicVenues(page = 0): Promise<{content: PublicVenue[]; hasNext: boolean}> {
      if (!Number.isSafeInteger(page)||page<0||page>100) throw new AccountApiError(400)
      const response = await call(`/venues?size=12&page=${page}&country=US`)
      requireOk(response)
      const payload=await response.json()
      if (!payload||!Array.isArray(payload.content)||payload.content.length>12||typeof payload.hasNext!=='boolean') throw new AccountApiError(502)
      const content=payload.content.map((row:unknown)=>publicVenue(row))
      if(new Set(content.map((row:PublicVenue)=>row.id)).size!==content.length)throw new AccountApiError(502)
      return {content,hasNext:payload.hasNext}
    },
    async publicVenue(id: string): Promise<PublicVenue | null> {
      if(!isUuid(id)) throw new AccountApiError(400)
      const response=await call(`/venues/${id}?country=US`)
      if(response.status===404)return null
      requireOk(response)
      return publicVenue(await response.json(),id)
    },
    async venues(page = 0, usOnly = false): Promise<{ content: AccountVenue[]; hasNext: boolean }> {
      const response = await call(`/venues?size=25&page=${page}${usOnly ? '&country=US' : ''}`)
      requireOk(response)
      const payload = await response.json()
      return {
        content: (payload.content as AccountVenue[]).filter(venue => isUuid(venue.id) && (!usOnly||venue.country==='US')),
        hasNext: payload.hasNext === true,
      }
    },
    async venue(id: string, usOnly = false): Promise<AccountVenue | null> {
      if (!isUuid(id)) return null
      const response = await call(`/venues/${id}${usOnly?'?country=US':''}`)
      if (response.status === 404) return null
      requireOk(response)
      const venue=await response.json() as AccountVenue
      return usOnly&&venue.country!=='US'?null:venue
    },
    async fitFacts(id: string): Promise<VenueFitFacts | null> {
      if (!isUuid(id)) return null
      const response = await call(`/venues/${id}/fit-facts`)
      if (response.status === 404) return null
      requireOk(response)
      return response.json()
    },
    async get(token: string): Promise<AccountDraft | null> {
      const response = await call('/enquiry-draft', {}, token)
      if (response.status === 404) return null
      requireOk(response)
      const result = await response.json() as AccountDraft
      if (!validConfirmationNeeds(result.confirmationNeeds ?? [])) throw new AccountApiError(502)
      return result
    },
    async save(token: string, input: AccountDraftInput, consent: boolean): Promise<AccountDraft> {
      if (!consent || !isUuid(input.venueId) || !validConfirmationNeeds(input.confirmationNeeds ?? [])) throw new AccountApiError(400)
      const response = await call('/enquiry-draft', {
        method: 'PUT', body: JSON.stringify({ ...input, confirmationNeeds: input.confirmationNeeds ?? [], agreedToSave: true }),
      }, token)
      requireOk(response)
      const saved = await response.json() as AccountDraft
      if (!validConfirmationNeeds(saved.confirmationNeeds ?? []) ||
        JSON.stringify([...(saved.confirmationNeeds ?? [])].sort()) !== JSON.stringify([...(input.confirmationNeeds ?? [])].sort())) throw new AccountApiError(502)
      return saved
    },
    async review(token: string): Promise<AccountReview | null> {
      const response = await call('/enquiry-review', {}, token)
      if (response.status === 404) return null
      requireOk(response)
      const result = await response.json() as AccountReview
      if (!validConfirmationNeeds(result.confirmationNeeds ?? []) || !isUuid(result.reference) || !['PENDING_REVIEW', 'CHECKED', 'NEEDS_CONFIRMATION'].includes(result.status)) throw new AccountApiError(502)
      return result
    },
    async queueReview(token: string, draft: AccountDraft, key: string, consent: boolean): Promise<AccountReview> {
      if (!consent || !validConfirmationNeeds(draft.confirmationNeeds ?? []) || !isUuid(draft.reference) || !isUuid(draft.venueId) || !isUuid(key)) throw new AccountApiError(400)
      const response = await call('/enquiry-review', {
        method: 'POST', body: JSON.stringify({
          requestKey: key, draftReference: draft.reference, venueId: draft.venueId,
          eventDate: draft.eventDate, guestCount: draft.guestCount, layout: draft.layout,
          outsideCateringRequired: draft.outsideCateringRequired, confirmationNeeds: draft.confirmationNeeds ?? [], agreedToInternalReview: true,
        }),
      }, token)
      requireOk(response)
      const result = await response.json() as AccountReview
      if (!validConfirmationNeeds(result.confirmationNeeds ?? []) || !isUuid(result.reference) || !['PENDING_REVIEW', 'CHECKED', 'NEEDS_CONFIRMATION', 'WITHDRAWN'].includes(result.status)) throw new AccountApiError(502)
      if (result.status !== 'WITHDRAWN' && JSON.stringify([...(result.confirmationNeeds ?? [])].sort()) !== JSON.stringify([...(draft.confirmationNeeds ?? [])].sort())) throw new AccountApiError(502)
      return result
    },
    async withdrawReview(token: string, reference: string): Promise<void> {
      if (!isUuid(reference)) throw new AccountApiError(400)
      requireOk(await call('/enquiry-review/' + reference, { method: 'DELETE' }, token))
    },
    async ownerRecipient(token: string, reference: string): Promise<OwnerRecipient | null> {
      if (!isUuid(reference)) throw new AccountApiError(400)
      const response = await call('/enquiry-review/' + reference + '/owner-sharing', {}, token)
      if (response.status === 404) return null
      requireOk(response)
      const recipient = await response.json() as OwnerRecipient
      if (!isUuid(recipient.verificationId) || !recipient.venueName || !recipient.businessName) throw new AccountApiError(502)
      return recipient
    },
    async shareWithOwner(token: string, reference: string, verificationId: string, consent: boolean): Promise<OwnerRecipient> {
      if (!consent || !isUuid(reference) || !isUuid(verificationId)) throw new AccountApiError(400)
      const response = await call('/enquiry-review/' + reference + '/owner-sharing', {
        method: 'PUT', body: JSON.stringify({ verificationId, agreedToOwnerReview: true }),
      }, token)
      requireOk(response)
      const result = await response.json() as OwnerRecipient
      if (result.verificationId !== verificationId || !result.sharedAt) throw new AccountApiError(502)
      return result
    },
    async revokeOwnerShare(token: string, reference: string): Promise<void> {
      if (!isUuid(reference)) throw new AccountApiError(400)
      requireOk(await call('/enquiry-review/' + reference + '/owner-sharing', { method: 'DELETE' }, token))
    },
    async deleteAccount(token: string, password: string, consent: boolean): Promise<void> {
      if (!consent || !password.trim() || password.length > 256) throw new AccountApiError(400)
      requireOk(await call('/auth/me/delete', {
        method: 'POST', body: JSON.stringify({password, confirmPermanentDeletion: true}),
      }, token))
    },
    async remove(token: string): Promise<void> {
      requireOk(await call('/enquiry-draft', { method: 'DELETE' }, token))
    },
  }
}
