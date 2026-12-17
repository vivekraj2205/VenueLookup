import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { PreviewError, readSession, request, saveSession } from './api/booking-preview.ts'
import type { Auth, Booking, BookingInput, Page, Venue } from './api/booking-preview.ts'
import './BookingPreview.css'

function errorText(error: unknown) {
  return error instanceof PreviewError ? error.message : 'Could not reach the local booking API. Check that Spring Boot is running.'
}

export default function BookingPreview() {
  const [session, setSession] = useState(readSession)
  const [register, setRegister] = useState(false)
  const [venues, setVenues] = useState<Venue[]>([])
  const [venueId, setVenueId] = useState('')
  const [bookings, setBookings] = useState<Booking[]>([])
  const [page, setPage] = useState(0)
  const [hasNext, setHasNext] = useState(false)
  const [busy, setBusy] = useState(false)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [refresh, setRefresh] = useState(0)
  const venue = venues.find(v => v.id === venueId)

  useEffect(() => {
    if (!session) return
    const controller = new AbortController()
    request<Page<Venue>>('/venues?size=50', { signal: controller.signal })
      .then(result => setVenues(result.content))
      .catch((cause: unknown) => { if (!controller.signal.aborted) setError(errorText(cause)) })
    return () => controller.abort()
  }, [session])

  useEffect(() => {
    if (!session) return
    const controller = new AbortController()
    request<Page<Booking>>('/bookings/mine?page=' + page, { token: session.token, signal: controller.signal })
      .then(result => {
        if (!controller.signal.aborted) {
          setBookings(result.content)
          setHasNext(result.hasNext)
          setLoading(false)
        }
      })
      .catch((cause: unknown) => {
        if (controller.signal.aborted) return
        setLoading(false)
        if (cause instanceof PreviewError && cause.status === 401) {
          saveSession(null)
          setSession(null)
          setBookings([])
          setHasNext(false)
          setPage(0)
        }
        setError(errorText(cause))
      })
    return () => controller.abort()
  }, [session, page, refresh])

  function clearSession() {
    saveSession(null)
    setSession(null)
    setVenueId('')
    setVenues([])
    setBookings([])
    setHasNext(false)
    setPage(0)
    setLoading(false)
    setNotice('')
  }

  async function signIn(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const data = new FormData(event.currentTarget)
    const email = String(data.get('email')).trim()
    const password = String(data.get('password'))
    setBusy(true)
    setError('')
    try {
      const auth = await request<Auth>(register ? '/auth/register' : '/auth/login', {
        body: register ? { email, password, displayName: String(data.get('displayName')).trim(), role: 'CUSTOMER' } : { email, password },
      })
      if (auth.user.role !== 'CUSTOMER') {
        setError('Use a customer account for this booking preview.')
        return
      }
      const next = { token: auth.accessToken, name: auth.user.displayName, expiresAt: Date.now() + auth.expiresInSeconds * 1000 }
      saveSession(next)
      setLoading(true)
      setSession(next)
    } catch (cause) {
      setError(errorText(cause))
    } finally {
      setBusy(false)
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!session || !venue || busy) return
    const form = event.currentTarget
    const data = new FormData(form)
    const input: BookingInput = {
      venueId: venue.id,
      date: String(data.get('date')),
      start: String(data.get('start')),
      end: String(data.get('end')),
      guests: Number(data.get('guests')),
      event: String(data.get('event')),
      message: String(data.get('message')).trim(),
    }
    setBusy(true)
    setError('')
    setNotice('')
    try {
      const result = await request<Booking>('/bookings', { token: session.token, body: input })
      form.reset()
      setNotice('Request ' + result.reference + ' saved. It is not a confirmed booking or a payment.')
      setPage(0)
      setLoading(true)
      setRefresh(value => value + 1)
    } catch (cause) {
      if (cause instanceof PreviewError && cause.status === 401) clearSession()
      setError(errorText(cause))
    } finally {
      setBusy(false)
    }
  }

  return <main className="booking-preview">
    <p><a href={import.meta.env.BASE_URL}>← Back to demo</a></p>
    <h1>Backend booking preview</h1>
    <p>Local development only. Requests are stored by the Java API. No payment is collected.</p>
    {error && <p role="alert">{error}</p>}
    {notice && <p role="status">{notice}</p>}
    {!session ? <section>
      <h2>{register ? 'Create a customer account' : 'Customer sign-in'}</h2>
      <form onSubmit={signIn}>
        {register && <label>Name<input name="displayName" autoComplete="name" required maxLength={120} /></label>}
        <label>Email<input name="email" type="email" autoComplete="username" required maxLength={320} /></label>
        <label>Password<input name="password" type="password" autoComplete={register ? 'new-password' : 'current-password'} required minLength={register ? 12 : undefined} maxLength={register ? 72 : 256} /></label>
        <button disabled={busy}>{register ? 'Create account' : 'Sign in'}</button>
      </form>
      <button type="button" disabled={busy} onClick={() => { setRegister(!register); setError('') }}>
        {register ? 'Use an existing account' : 'Create an account'}
      </button>
    </section> : <>
      <p>Signed in as {session.name}. <button type="button" disabled={busy} onClick={() => { clearSession(); setError('') }}>Sign out</button></p>
      <section>
        <h2>Request a venue</h2>
        {!venues.length && <p>No venues loaded. The local development profile seeds approved venues.</p>}
        <label>Venue<select value={venueId} onChange={e => setVenueId(e.target.value)} disabled={busy}>
          <option value="">Choose an approved venue</option>
          {venues.map(v => <option key={v.id} value={v.id}>{v.name} · {v.city}</option>)}
        </select></label>
        {venue && <form key={venue.id} onSubmit={submit}>
          <label>Date<input name="date" type="date" required /></label>
          <div className="preview-times">
            <label>Start time<input name="start" type="time" required /></label>
            <label>End time<input name="end" type="time" required /></label>
          </div>
          <label>Guests<input name="guests" type="number" min={1} max={venue.capacity} required /></label>
          <label>Event<select name="event" required defaultValue="">
            <option value="">Choose an event type</option>
            {venue.eventTypes.map(value => <option key={value}>{value}</option>)}
          </select></label>
          <label>Note (optional)<textarea name="message" rows={3} maxLength={500} /></label>
          <button disabled={busy}>Submit booking request</button>
        </form>}
      </section>
      <section>
        <h2>My booking requests</h2>
        {loading ? <p>Loading requests…</p> : bookings.length ? <ul>{bookings.map(b => <li key={b.id}>
          <strong>{b.reference} · {b.venueName}</strong><br />{b.date} · {b.start}–{b.end} · {b.status}
        </li>)}</ul> : <p>No requests on this page.</p>}
        <button type="button" disabled={loading} onClick={() => { setLoading(true); setRefresh(value => value + 1) }}>Refresh</button>
        {page > 0 && <button type="button" disabled={loading} onClick={() => { setLoading(true); setPage(page - 1) }}>Previous</button>}
        {hasNext && <button type="button" disabled={loading} onClick={() => { setLoading(true); setPage(page + 1) }}>Next</button>}
      </section>
    </>}
  </main>
}
