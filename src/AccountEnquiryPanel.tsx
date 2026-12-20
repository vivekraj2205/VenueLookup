import './AccountEnquiryPanel.css'
import { useEffect, useState, type FormEvent } from 'react'
import {
  accountApiOrigin, AccountApiError, createAccountEnquiryApi, draftFitNotes, httpsSource, knownFitConflict,
  type AccountDraft, type AccountVenue, type EnquiryLayout, type VenueFitFacts,
} from './business/account-enquiry'
import { formatLocalDate, getLocalDateString } from './business/local-date'

const origin = accountApiOrigin(import.meta.env.VITE_ENQUIRY_API_ORIGIN)
const api = origin ? createAccountEnquiryApi(origin) : null

type Session = {
  token: string
  draft: AccountDraft | null
  venues: AccountVenue[]
  hasNext: boolean
}

function errorMessage(error: unknown, fallback: string) {
  if (!(error instanceof AccountApiError)) return fallback
  if (error.status === 401) return 'Sign-in failed or expired. Check your credentials and try again.'
  if (error.status === 403) return 'Use a customer account for account drafts.'
  if (error.status === 422) return 'That venue is no longer approved or cannot fit your guest count, layout or catering requirements.'
  if (error.status === 400) return 'Check the venue, event date, guest count and save permission.'
  if (error.status === 429) return 'Too many attempts. Wait before trying again.'
  return fallback
}

export function AccountEnquiryPanel() {
  const [session, setSession] = useState<Session | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  if (!api) return null
  const client = api

  async function signIn(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    setBusy(true)
    setError('')
    const form = event.currentTarget
    const data = new FormData(form)
    const password = String(data.get('password') ?? '')
    form.reset()
    try {
      const token = await client.login(String(data.get('email') ?? '').trim(), password)
      const [draft, venues] = await Promise.all([client.get(token), client.venues()])
      const savedVenue = draft && !venues.content.some(venue => venue.id === draft.venueId)
        ? await client.venue(draft.venueId).catch(() => null)
        : null
      setSession({ token, draft, venues: savedVenue ? [...venues.content, savedVenue] : venues.content, hasNext: venues.hasNext })
    } catch (error) {
      setError(errorMessage(error, 'Could not open your account draft. Check the API connection and try again.'))
    } finally {
      setBusy(false)
    }
  }

  return <section className="preferences-panel account-enquiry-panel" aria-labelledby="account-enquiry-title">
    <div>
      <div className="eyebrow">OPT-IN ACCOUNT PREVIEW</div>
      <h2 id="account-enquiry-title">Private account enquiry</h2>
      <p>Save one private draft to your account and reopen it after signing in on another device. This is separate from the browser demo. No venue is notified.</p>
    </div>
    {session
      ? <SignedInDraft session={session} signOut={(expired) => {
        if (expired) setError('Your session expired. Sign in again to see whether your draft was saved.')
        setSession(null)
      }} />
      : <form onSubmit={signIn}>
        <div className="preferences-grid">
          <label>Account email<input type="email" name="email" autoComplete="username" required /></label>
          <label>Account password<input type="password" name="password" autoComplete="current-password" required /></label>
        </div>
        <button type="submit" className="button-primary" disabled={busy}>{busy ? 'Signing in…' : 'Sign in to account'}</button>
      </form>}
    {error && <p role="alert">{error}</p>}
  </section>
}

function SignedInDraft({ session, signOut }: { session: Session; signOut: (expired?: boolean) => void }) {
  const [draft, setDraft] = useState(session.draft)
  const [editing, setEditing] = useState(!session.draft)
  const [venues, setVenues] = useState(session.venues)
  const [page, setPage] = useState(0)
  const [hasNext, setHasNext] = useState(session.hasNext)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [confirmDelete, setConfirmDelete] = useState(false)
  const selected = venues.find(venue => venue.id === draft?.venueId)
  const client = api!
  const [venueChoice, setVenueChoice] = useState(draft?.venueId ?? '')
  const [fitResult, setFitResult] = useState<{id: string; facts: VenueFitFacts | null} | null>(null)
  const factVenue = editing ? venueChoice : (draft?.venueId ?? '')
  const fit = fitResult?.id === factVenue ? fitResult.facts : null

  useEffect(() => {
    if (!factVenue) return
    let active = true
    void client.fitFacts(factVenue).then(
      facts => { if (active) setFitResult({ id: factVenue, facts }) },
      () => { if (active) setFitResult({ id: factVenue, facts: null }) },
    )
    return () => { active = false }
  }, [client, factVenue])

  async function handle(action: () => Promise<void>) {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      await action()
    } catch (error) {
      if (error instanceof AccountApiError && error.status === 401) signOut(true)
      else setError(errorMessage(error, 'The request did not complete. Sign in again to check the saved draft before retrying.'))
    } finally {
      setBusy(false)
    }
  }

  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const fields = new FormData(event.currentTarget)
    const venueId = String(fields.get('accountVenueId') ?? '')
    const consent = fields.get('accountConsent') === 'on'
    const guestCount = Number(fields.get('accountGuestCount'))
    if (!consent || !venues.some(venue => venue.id === venueId) || !Number.isSafeInteger(guestCount) || guestCount < 1) {
      setError('Choose a catalogue venue, enter a positive guest count and agree to save to your account.')
      return
    }
    const input = {
      venueId, guestCount, eventDate: String(fields.get('accountEventDate') ?? ''),
      layout: String(fields.get('accountLayout')) as EnquiryLayout,
      outsideCateringRequired: fields.get('accountCatering') === 'on',
    }
    const conflict = knownFitConflict(input, fit)
    if (conflict) { setError(conflict); return }
    void handle(async () => {
      const saved = await client.save(session.token, input, consent)
      setDraft(saved)
      setEditing(false)
    })
  }

  return <>
    <button type="button" className="button-outline" onClick={() => signOut()} disabled={busy}>Sign out of account</button>
    {!editing && draft ? <>
      <p role="status"><b>Account draft saved · {draft.reference}</b> · {selected?.name ?? 'Venue details not loaded'} · {formatLocalDate(draft.eventDate)} · {draft.guestCount} guests</p>
      <ul aria-label="Venue fit and unconfirmed details">{draftFitNotes(draft, fit).map(note => <li key={note}>{note}</li>)}</ul>
      <FitSources facts={fit} />
      <button type="button" className="button-outline" disabled={busy} onClick={() => { setConfirmDelete(false); setVenueChoice(draft.venueId); setEditing(true) }}>Edit account draft</button>
      {confirmDelete
        ? <button type="button" className="button-outline" disabled={busy} onClick={() => void handle(async () => {
          await client.remove(session.token)
          setDraft(null)
          setVenueChoice('')
          setConfirmDelete(false)
          setEditing(true)
        })}>Confirm delete from account</button>
        : <button type="button" className="button-outline" disabled={busy} onClick={() => setConfirmDelete(true)}>Delete account draft</button>}
      {confirmDelete && <button type="button" className="button-outline" disabled={busy} onClick={() => setConfirmDelete(false)}>Keep account draft</button>}
    </> : <form onSubmit={save}>
      <div className="preferences-grid">
        <label>Catalogue venue
          <select name="accountVenueId" required value={venues.some(venue => venue.id === venueChoice) ? venueChoice : ''} onChange={event => setVenueChoice(event.target.value)}>
            <option value="" disabled>Choose an approved venue</option>
            {venues.map(venue => <option value={venue.id} key={venue.id}>{venue.name}, {venue.city} (general max {venue.capacity})</option>)}
          </select>
        </label>
        <label>Account event date<input type="date" name="accountEventDate" min={getLocalDateString()} required defaultValue={draft?.eventDate} /></label>
        <label>Account guest count<input type="number" name="accountGuestCount" min={1} max={2147483647} step={1} required defaultValue={draft?.guestCount} /></label>
        <label>Requested layout<select name="accountLayout" defaultValue={draft?.layout ?? 'UNSPECIFIED'}>
          <option value="UNSPECIFIED">Not specified</option><option value="STANDING">Standing</option><option value="BANQUET">Banquet tables</option>
        </select></label>
      </div>
      {hasNext && <button type="button" className="button-outline" disabled={busy} onClick={() => void handle(async () => {
        const next = await client.venues(page + 1)
        setVenues(prev => [...prev, ...next.content.filter(venue => !prev.some(existing => existing.id === venue.id))])
        setPage(page + 1)
        setHasNext(next.hasNext)
      })}>Show more catalogue venues</button>}
      {fit && <ul aria-label="Published venue facts">
        {fit.banquetCapacity != null && <li>Published banquet capacity: {fit.banquetCapacity}.</li>}
        {fit.standingCapacity != null && <li>Published standing capacity: {fit.standingCapacity}.</li>}
        {fit.outsideCateringPolicy && <li>Published outside catering: {fit.outsideCateringPolicy === 'ALLOWED' ? 'permitted; conditions may apply' : 'not permitted'}.</li>}
      </ul>}
      <FitSources facts={fit} />
      <p>Missing details and availability stay unconfirmed. Saving does not reserve the venue.</p>
      <div className="planner-amenities">
        <label><input type="checkbox" name="accountCatering" defaultChecked={draft?.outsideCateringRequired} /> Outside catering required</label>
        <label><input type="checkbox" name="accountConsent" required /> Save this private draft to my account</label>
      </div>
      <button type="submit" className="button-primary" disabled={busy}>Save to account</button>
      {draft && <button type="button" className="button-outline" disabled={busy} onClick={() => setEditing(false)}>Cancel edits</button>}
    </form>}
    {error && <p role="alert">{error}</p>}
  </>
}


function FitSources({ facts }: { facts: VenueFitFacts | null }) {
  if (!facts) return null
  const capacity = httpsSource(facts.capacitySourceUrl)
  const catering = httpsSource(facts.cateringSourceUrl)
  return <p>Source checked {formatLocalDate(facts.reviewedOn)}.
    {capacity && <> <a href={capacity} target="_blank" rel="noreferrer">Capacity source</a>.</>}
    {catering && <> <a href={catering} target="_blank" rel="noreferrer">Catering source</a>.</>}
  </p>
}
