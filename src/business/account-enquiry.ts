export type EnquiryLayout = 'UNSPECIFIED' | 'STANDING' | 'BANQUET'
export type AccountDraftInput = {
  venueId: string
  eventDate: string
  guestCount: number
  layout: EnquiryLayout
  outsideCateringRequired: boolean
}
export type AccountDraft = AccountDraftInput & { reference: string }
export type AccountVenue = { id: string; name: string; city: string; capacity: number }

const isUuid = (id: string) => /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i.test(id)

export function accountApiOrigin(configured?: string): string | null {
  if (!configured) return null
  try {
    const url = new URL(configured)
    const local = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
    if ((url.protocol !== 'https:' && !(local && url.protocol === 'http:')) ||
        url.username || url.password || url.pathname !== '/' || url.search || url.hash) return null
    return url.origin
  } catch {
    return null
  }
}

export function draftFitNotes(draft: Pick<AccountDraftInput, 'layout' | 'outsideCateringRequired'>): string[] {
  const notes: string[] = []
  if (draft.layout === 'BANQUET') notes.push('Banquet seating capacity is unconfirmed.')
  if (draft.layout === 'STANDING') notes.push('Standing capacity is unconfirmed.')
  if (draft.layout === 'UNSPECIFIED') notes.push('Capacity by layout is unconfirmed.')
  if (draft.outsideCateringRequired) notes.push('Outside catering is unconfirmed.')
  notes.push('Availability is unconfirmed. No reservation has been made.')
  return notes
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
      ...init, headers, credentials: 'omit', cache: 'no-store', redirect: 'error',
    })
  }

  function requireOk(response: Response) {
    if (!response.ok) throw new AccountApiError(response.status)
  }

  return {
    async login(email: string, password: string): Promise<string> {
      const response = await call('/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) })
      requireOk(response)
      const auth = await response.json()
      if (auth.user?.role !== 'CUSTOMER') throw new AccountApiError(403)
      if (typeof auth.accessToken !== 'string' || !auth.accessToken) throw new AccountApiError(502)
      return auth.accessToken
    },
    async venues(page = 0): Promise<{ content: AccountVenue[]; hasNext: boolean }> {
      const response = await call(`/venues?size=25&page=${page}`)
      requireOk(response)
      const payload = await response.json()
      return {
        content: (payload.content as AccountVenue[]).filter(venue => isUuid(venue.id)),
        hasNext: payload.hasNext === true,
      }
    },
    async venue(id: string): Promise<AccountVenue | null> {
      if (!isUuid(id)) return null
      const response = await call(`/venues/${id}`)
      if (response.status === 404) return null
      requireOk(response)
      return response.json()
    },
    async get(token: string): Promise<AccountDraft | null> {
      const response = await call('/enquiry-draft', {}, token)
      if (response.status === 404) return null
      requireOk(response)
      return response.json()
    },
    async save(token: string, input: AccountDraftInput, consent: boolean): Promise<AccountDraft> {
      if (!consent || !isUuid(input.venueId)) throw new AccountApiError(400)
      const response = await call('/enquiry-draft', {
        method: 'PUT', body: JSON.stringify({ ...input, agreedToSave: true }),
      }, token)
      requireOk(response)
      return response.json()
    },
    async remove(token: string): Promise<void> {
      requireOk(await call('/enquiry-draft', { method: 'DELETE' }, token))
    },
  }
}
