export type Venue = { id: string; name: string; city: string; capacity: number; eventTypes: string[] }
export type Booking = { id: string; reference: string; venueName: string; date: string; start: string; end: string; status: string }
export type Page<T> = { content: T[]; hasNext: boolean }
export type Auth = { accessToken: string; expiresInSeconds: number; user: { role: string; displayName: string } }
export type Session = { token: string; name: string; expiresAt: number }
export type BookingInput = { venueId: string; date: string; start: string; end: string; guests: number; event: string; message: string }
const key = 'venuelookup-booking-preview-v1'

export class PreviewError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

export async function request<T>(path: string, options: { token?: string; body?: object; signal?: AbortSignal } = {}): Promise<T> {
  const response = await fetch('/booking-preview-api/api/v1' + path, {
    method: options.body ? 'POST' : 'GET',
    credentials: 'omit',
    cache: 'no-store',
    headers: {
      Accept: 'application/json',
      ...(options.body ? { 'Content-Type': 'application/json' } : {}),
      ...(options.token ? { Authorization: 'Bearer ' + options.token } : {}),
    },
    body: options.body ? JSON.stringify(options.body) : undefined,
    signal: options.signal,
  })
  if (!response.ok) {
    const error = await response.json().catch(() => null)
    throw new PreviewError(response.status, typeof error?.message === 'string'
      ? error.message
      : response.status === 401 ? 'Sign-in failed or expired.' : 'The booking API could not complete this request.')
  }
  return response.json() as Promise<T>
}

export function readSession(): Session | null {
  try {
    const stored = JSON.parse(sessionStorage.getItem(key) ?? 'null')
    if (typeof stored?.token === 'string' && typeof stored?.name === 'string' && Number.isFinite(stored?.expiresAt) && stored.expiresAt > Date.now()) {
      return stored
    }
    sessionStorage.removeItem(key)
  } catch {
    // The preview still works in memory if the browser blocks storage.
  }
  return null
}

export function saveSession(session: Session | null) {
  try {
    if (session) sessionStorage.setItem(key, JSON.stringify(session))
    else sessionStorage.removeItem(key)
  } catch {
    // Browser storage is optional.
  }
}
