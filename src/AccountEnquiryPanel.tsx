import './AccountEnquiryPanel.css'
import {VenueExplorer,type VenueSelection} from './VenueExplorer'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import {
  accountApiOrigin, hostedPilotOrigin, AccountApiError, createAccountEnquiryApi, draftFitNotes, httpsSource, knownFitConflict,
  type AccountDraft, type PublicVenue, type AccountReview, type OwnerRecipient, type AccountVenue, type EnquiryLayout, type VenueFitFacts,
  type CatalogueBrief, type CatalogueMatch, catalogueListingNotes, reviewStatusText, validConfirmationNeeds,
} from './business/account-enquiry'
import { formatLocalDate, getLocalDateString } from './business/local-date'
import { createLocalSemanticSession, localSemanticEnabled, localSemanticScores } from './business/local-semantic'
import { usStates, usdCents, isUsState, type UsState } from './business/us-market'
import { canSuggestEvent, suggestEvent } from './business/intent-suggestion'
import { needsCatalogueConfirmation, positiveRankingText, rankCatalogueSections } from './business/catalogue-rank'
import { CATALOGUE_BRIEF_LIMIT, catalogueAmenities, catalogueEvents, emptyCatalogueBrief, parseCatalogueBrief, type CatalogueBriefFields } from './business/catalogue-brief'

const hosted = import.meta.env.VITE_PILOT_MODE === '1'
const origin = hosted ? hostedPilotOrigin(import.meta.env.VITE_ENQUIRY_API_ORIGIN) : accountApiOrigin(import.meta.env.VITE_ENQUIRY_API_ORIGIN)
const api = origin ? createAccountEnquiryApi(origin) : null

type Session = {
  token: string
  draft: AccountDraft | null
  review: AccountReview | null
  venues: AccountVenue[]
  hasNext: boolean
  suggestion?: CatalogueBrief & { venueId: string; confirmationNeeds?: string[]; selectedVenue?: PublicVenue }
}

function errorMessage(error: unknown, fallback: string) {
  if (!(error instanceof AccountApiError)) return fallback
  if (error.status === 401) return 'Sign-in failed or expired. Check your credentials and try again.'
  if (error.status === 403) return 'Use a customer account for account drafts.'
  if (error.status === 422) return 'That venue is no longer approved or cannot fit your guest count, layout or catering requirements.'
  if (error.status === 409) return 'Review not queued. Sign in again to check your current draft and any pending review, or wait if you reached the daily limit.'
  if (error.status === 400) return 'Check the venue, event date, guest count and save permission.'
  if (error.status === 429) return 'Too many attempts. Wait before trying again.'
  return fallback
}

export function AccountEnquiryPanel() {
  const [inspection,setInspection]=useState<VenueSelection|null>(null)
  const accountPanel=useRef<HTMLElement>(null)
  const [session, setSession] = useState<Session | null>(null)
  const [suggestion, setSuggestion] = useState<Session['suggestion']>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [accountOpen, setAccountOpen] = useState(!hosted)
  const [registering, setRegistering] = useState(false)
  const [recovering, setRecovering] = useState(false)
  const [notice, setNotice] = useState('')
  useEffect(()=>{if(hosted&&accountOpen)accountPanel.current?.focus()},[accountOpen])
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
    let created = false
    try {
      const email = String(data.get('email') ?? '').trim()
      const token = hosted && registering
        ? await client.register(email, password, String(data.get('displayName') ?? ''), data.get('registrationConsent') === 'on', String(data.get('invitationCode') ?? '').trim())
        : await client.login(email, password)
      created = hosted && registering
      if (created) setRegistering(false)
      const [draft, venues, review] = await Promise.all([client.get(token), client.venues(0,hosted), client.review(token)])
      const preferred = draft?.venueId ?? review?.venueId ?? suggestion?.venueId
      const preferredVenue = preferred && !venues.content.some(venue => venue.id === preferred)
        ? await client.venue(preferred,hosted).catch(() => null)
        : null
      setSession({
        token, draft, review, venues: preferredVenue ? [...venues.content, preferredVenue] : venues.content,
        hasNext: venues.hasNext, suggestion: draft ? undefined : suggestion,
      })
      if(!draft)setSuggestion(undefined)
    } catch (error) {
      if (created) setError('Account created, but its data could not be loaded. Sign in again.')
      else if (hosted && registering) setError(error instanceof AccountApiError && error.status === 400
        ? 'Check your invitation code, name, email and password (12 characters minimum, 72 UTF-8 bytes maximum).'
        : error instanceof AccountApiError && error.status === 403 ? 'The invitation is invalid, expired, already used, or for another account.'
        : error instanceof AccountApiError && error.status === 429 ? 'Too many attempts. Wait before trying again.'
        : 'Account creation could not be confirmed. If you already have an account, sign in; otherwise check the connection and retry.')
      else setError(errorMessage(error, 'Could not open your account draft. Check the API connection and try again.'))
    } finally {
      setBusy(false)
    }
  }

  async function recover(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const form = event.currentTarget
    const data = new FormData(form)
    setBusy(true); setError(''); setNotice('')
    form.reset()
    try {
      const password = String(data.get('newPassword') ?? '')
      if (password !== data.get('confirmation')) throw new AccountApiError(400)
      await client.recover(String(data.get('recoveryCode') ?? '').trim(), password)
      setRecovering(false)
      setNotice('Password changed. Sign in with your new password. Prior sessions are no longer valid.')
    } catch (e) {
      setError(e instanceof AccountApiError && e.status === 403 ? 'Recovery code is invalid, expired, or already used.'
        : e instanceof AccountApiError && e.status === 400 ? 'Check your code and matching passwords (12 characters minimum, 72 UTF-8 bytes maximum).'
        : e instanceof AccountApiError && e.status === 429 ? 'Too many attempts. Wait before trying again.'
        : 'Recovery could not be confirmed. Try signing in with the new password or contact your verified operator.')
    } finally { setBusy(false) }
  }

  return <section className="preferences-panel account-enquiry-panel" aria-labelledby="account-enquiry-title">
    <div>
      <div className="eyebrow">{hosted ? 'DISCOVER · SHORTLIST · REVIEW' : 'OPT-IN ACCOUNT PREVIEW'}</div>
      <h2 id="account-enquiry-title">{hosted ? 'Find venues for your event' : 'Private account enquiry'}</h2>
      <p>Save one private draft to your account and reopen it after signing in on another device. {!hosted && 'This is separate from the browser demo. '}No venue is notified.</p>
    </div>
    {hosted && !session && !accountOpen && <button className="button-outline account-access" type="button" onClick={() => setAccountOpen(true)}>Sign in / My enquiry</button>}
    <CatalogueShortlist onChoose={!busy && (hosted || !session) ? (brief, venueId, confirmationNeeds,match) => {
      if(hosted){setInspection({brief,venueId,confirmationNeeds,match});return}
      if(!session){setSuggestion({...brief,venueId,confirmationNeeds});setAccountOpen(true)}
    } : undefined} onReset={() => {setSuggestion(undefined);setInspection(null)}} />
    {hosted && <VenueExplorer client={client} origin={origin!} selection={inspection} onInspect={setInspection} onClose={()=>setInspection(null)} disabled={busy}
      onChoose={(chosen,venue)=>{setSuggestion({...chosen.brief,venueId:chosen.venueId,confirmationNeeds:chosen.confirmationNeeds,selectedVenue:venue});setAccountOpen(true);setInspection(null);requestAnimationFrame(()=>accountPanel.current?.focus())}}/>}
    <section ref={accountPanel} tabIndex={-1} aria-label="My private enquiry" className="private-enquiry-area">
    {suggestion && !session && <p role="status">Selection ready. Sign in to review a private draft. The draft carries the venue, guest count, layout, catering requirement and selected confirmation labels; other details need separate confirmation. Nothing has been saved.</p>}
    {session
      ? <SignedInDraft session={session} pending={suggestion} clearPending={()=>setSuggestion(undefined)} signOut={(expired, deleted) => {
        if (deleted) setError("Your account and enquiry data were deleted.")
        else if (expired) setError('Your session expired. Sign in again to see whether your draft was saved.')
        setSession(null);setSuggestion(undefined); if (hosted) setAccountOpen(false)
      }} />
      : !accountOpen ? null : hosted && recovering ? <form onSubmit={recover}>
        <h3>Use an operator-issued recovery code</h3>
        <p>Only an independently verified pilot operator can provide a short-lived code. No reset email is sent. Your existing account and saved drafts remain unchanged.</p>
        <label>One-time recovery code<input name="recoveryCode" type="password" autoComplete="off" pattern="[a-f0-9]{64}" required minLength={64} maxLength={64} disabled={busy} /></label>
        <label>New password<input name="newPassword" type="password" autoComplete="new-password" required minLength={12} maxLength={72} disabled={busy} /></label>
        <label>Confirm new password<input name="confirmation" type="password" autoComplete="new-password" required minLength={12} maxLength={72} disabled={busy} /></label>
        <button className="button-primary" type="submit" disabled={busy}>Change password</button>
        <button className="button-outline" type="button" disabled={busy} onClick={() => { setRecovering(false); setError('') }}>Back to sign in</button>
      </form> : <form key={registering ? 'register' : 'login'} onSubmit={signIn}>
        {hosted && <h3>{registering ? 'Create a customer account' : 'Sign in to save a private enquiry'}</h3>}
        <div className="preferences-grid">
          {hosted && registering && <label>Display name<input name="displayName" autoComplete="name" maxLength={120} required disabled={busy} /></label>}
          <label>Account email<input type="email" name="email" autoComplete="username" maxLength={320} required disabled={busy} /></label>
          <label>Account password<input type="password" name="password" autoComplete={registering ? 'new-password' : 'current-password'} minLength={registering ? 12 : undefined} maxLength={registering ? 72 : 256} required disabled={busy} /></label>
        </div>
        {hosted && registering && <><label>One-time invitation code<input type="password" name="invitationCode" autoComplete="off" pattern="[a-f0-9]{64}" minLength={64} maxLength={64} required disabled={busy} /></label><p>Registration is invitation-only. Use the email attached to your invitation. This pilot does not automatically verify addresses; customer recovery requires an independently verified operator. Your email and display name are used for your account, not shown to venue owners.</p>
          <label className="registration-consent"><input type="checkbox" name="registrationConsent" required disabled={busy} /> Create my private customer account.</label></>}
        <button type="submit" className="button-primary" disabled={busy}>{busy ? 'Working…' : registering ? 'Create account' : 'Sign in to account'}</button>
        {hosted && <button type="button" className="button-outline" disabled={busy} onClick={() => {setRegistering(!registering);setError('')}}>{registering ? 'Back to sign in' : 'Use a customer invitation'}</button>}
        {hosted && <button className="button-outline" type="button" disabled={busy} onClick={() => { setAccountOpen(false); setRegistering(false); setError('') }}>Close account sign-in</button>}
        {hosted && !registering && <button className="button-outline" type="button" disabled={busy} onClick={() => {setRecovering(true);setError('');setNotice('')}}>Use a recovery code</button>}
      </form>}
    {notice && !session && <p role="status">{notice}</p>}
    {error && <p role="alert">{error}</p>}
    </section>
  </section>
}

function SignedInDraft({ session, pending,clearPending,signOut }: { session: Session; pending?:Session['suggestion'];clearPending:()=>void; signOut: (expired?: boolean, deleted?: boolean) => void }) {
  const [draft, setDraft] = useState(session.draft)
  const [review, setReview] = useState(session.review)
  const [reviewConsent, setReviewConsent] = useState(false)
  const [confirmWithdraw, setConfirmWithdraw] = useState(false)
  const [reviewKey, setReviewKey] = useState<{snapshot: string; key: string} | null>(null)
  const [prefill, setPrefill] = useState(session.suggestion)
  const [editing, setEditing] = useState(!session.draft)
  const [venues, setVenues] = useState(()=>session.suggestion?.selectedVenue&&!session.venues.some(v=>v.id===session.suggestion!.venueId)?[...session.venues,session.suggestion.selectedVenue]:session.venues)
  const [formRevision,setFormRevision]=useState(0)
  const [page, setPage] = useState(0)
  const [hasNext, setHasNext] = useState(session.hasNext)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [deleteAccountOpen, setDeleteAccountOpen] = useState(false)
  const [deleteConsent, setDeleteConsent] = useState(false)
  const selected = venues.find(venue => venue.id === draft?.venueId)
  const client = api!
  const [venueChoice, setVenueChoice] = useState(draft?.venueId ?? session.suggestion?.venueId ?? '')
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
      confirmationNeeds: fields.getAll('confirmationNeed').map(String),
    }
    if (!validConfirmationNeeds(input.confirmationNeeds)) { setError('Invalid confirmation labels.'); return }
    const conflict = knownFitConflict(input, fit)
    if (conflict) { setError(conflict); return }
    void handle(async () => {
      const saved = await client.save(session.token, input, consent)
      setDraft(saved)
      setReviewConsent(false)
      setPrefill(undefined)
      setEditing(false)
    })
  }

  return <>
    {pending?.selectedVenue&&<section aria-label="Selected venue"><p>Selected {pending.selectedVenue.name}. Your saved draft will not change until you explicitly save.</p>
      <button type="button" className="button-primary" disabled={busy} onClick={()=>{const v=pending.selectedVenue!;setVenues(prev=>prev.some(x=>x.id===v.id)?prev:[...prev,v]);setPrefill(pending);setVenueChoice(v.id);setEditing(true);setFormRevision(n=>n+1);clearPending()}}>Review selected venue</button>
      <button type="button" className="button-outline" disabled={busy} onClick={clearPending}>Keep current draft</button></section>}
    <button type="button" className="button-outline" onClick={() => signOut()} disabled={busy}>Sign out of account</button>
    <section aria-label="Account privacy">
      <p>Private drafts and active reviews expire after 90 days (draft inactivity or review creation), or 30 days after the event. Withdrawn retry records expire after 7 days. Cleanup runs hourly in the hosted pilot.</p>
      {!deleteAccountOpen ? <button type="button" className="button-outline" disabled={busy} onClick={() => setDeleteAccountOpen(true)}>Delete my account permanently</button>
        : <form onSubmit={event => {
          event.preventDefault()
          if (!deleteConsent || busy) return
          const form = event.currentTarget
          const password = String(new FormData(form).get('deletionPassword') ?? '')
          form.reset(); setDeleteConsent(false); setError(''); setBusy(true)
          void client.deleteAccount(session.token, password, deleteConsent).then(
            () => signOut(false, true),
            e => setError(e instanceof AccountApiError && e.status === 409
              ? 'Deletion blocked by existing records. No account data was removed.'
              : e instanceof AccountApiError && e.status === 401
              ? 'Password or session invalid. Check your credentials.'
              : e instanceof AccountApiError && e.status === 429
              ? 'Too many attempts. Wait before trying again.'
              : 'Deletion could not be confirmed. Sign in again to check before retrying.'),
          ).finally(() => setBusy(false))
        }}>
          <p>This permanently erases your customer account, private drafts, reviews and owner access. It cannot erase information already viewed or retained in backups until their expiry. {!hosted && ' This does not delete any separate browser-demo data.'}</p>
          <label>Current account password<input type="password" name="deletionPassword" autoComplete="current-password" maxLength={256} required disabled={busy} /></label>
          <label><input type="checkbox" checked={deleteConsent} disabled={busy} onChange={e => setDeleteConsent(e.target.checked)} /> I understand that this action is permanent.</label>
          <button type="submit" className="button-outline" disabled={busy || !deleteConsent}>Confirm permanent account deletion</button>
          <button type="button" className="button-outline" disabled={busy} onClick={() => {setDeleteAccountOpen(false);setDeleteConsent(false)}}>Keep my account</button>
        </form>}
    </section>
    {review && <section aria-label="Internal enquiry review">
      <p role="status"><b>{reviewStatusText(review.status)} · {review.reference}</b></p>
      {review.reviewedAt && <p>Internal review recorded {new Date(review.reviewedAt).toLocaleString()}.</p>}
      <p>{venues.find(venue => venue.id === review.venueId)?.name ?? 'Selected catalogue venue'} · {review.eventDate ? formatLocalDate(review.eventDate) : 'Date not available'} · {review.guestCount} guests · {review.layout?.toLowerCase()} {review.outsideCateringRequired ? '· Outside catering requested' : ''}</p>
      {!!review.confirmationNeeds?.length && <aside aria-label="Unresolved confirmation needs"><b>Still unconfirmed</b><ul>{review.confirmationNeeds.map(need => <li key={need}>{need}</li>)}</ul></aside>}
      {review.status === 'CHECKED' && <p>At the time of the internal review, the published facts supported the requested layout and catering requirement. Facts may change; this is not venue approval.</p>}
      {review.status === 'NEEDS_CONFIRMATION' && <p>The platform could not confirm the requirements from current published facts. Check the latest venue details before proceeding.</p>}
      <p>This is a snapshot for the platform review team. Editing or deleting your private draft does not change it. No notification is sent; availability and price remain unconfirmed.</p>
      {review.status === 'CHECKED' && <OwnerShare key={review.reference} token={session.token} reference={review.reference} disabled={busy} signOut={signOut} />}
      <button type="button" className="button-outline" disabled={busy} onClick={() => void handle(async () => { setReview(await client.review(session.token)); setConfirmWithdraw(false) })}>Refresh review status</button>
      {confirmWithdraw ? <>
        <button type="button" className="button-outline" disabled={busy} onClick={() => void handle(async () => {
          await client.withdrawReview(session.token, review.reference)
          setReview(null); setConfirmWithdraw(false); setReviewConsent(false); setReviewKey(null)
        })}>Confirm withdrawal and erase review details</button>
        <button type="button" className="button-outline" disabled={busy} onClick={() => setConfirmWithdraw(false)}>Keep review request</button>
      </> : <button type="button" className="button-outline" disabled={busy} onClick={() => setConfirmWithdraw(true)}>Withdraw review request</button>}
    </section>}
    {!editing && draft ? <>
      <p role="status"><b>Account draft saved · {draft.reference}</b> · {selected?.name ?? 'Venue details not loaded'} · {formatLocalDate(draft.eventDate)} · {draft.guestCount} guests</p>
      <ul aria-label="Venue fit and unconfirmed details">{draftFitNotes(draft, fit).map(note => <li key={note}>{note}</li>)}</ul>
      <FitSources facts={fit} />
      {!!draft.confirmationNeeds?.length && <aside aria-label="Saved confirmation needs"><b>Still unconfirmed</b><ul>{draft.confirmationNeeds.map(need => <li key={need}>{need}</li>)}</ul></aside>}
      {!review && <section aria-label="Request internal review">
        <p>Optional: queue these saved event details for the platform team to review. No name, email or phone is shared with a venue, and this does not send an enquiry or reserve a date.</p>
        <label><input type="checkbox" checked={reviewConsent} disabled={busy} onChange={event => setReviewConsent(event.target.checked)} /> I agree to share this saved venue, event date, guest count, layout, catering requirement and selected confirmation labels with platform reviewers.</label>
        <button type="button" className="button-primary" disabled={busy || !reviewConsent || Boolean(knownFitConflict(draft, fit))} onClick={() => {
          const snapshot = JSON.stringify(draft)
          const key = reviewKey?.snapshot === snapshot ? reviewKey.key : crypto.randomUUID()
          setReviewKey({snapshot, key})
          void handle(async () => {
            const queued = await client.queueReview(session.token, draft, key, reviewConsent)
            setReview(queued.status === 'WITHDRAWN' ? null : queued)
            setReviewConsent(false)
          })
        }}>Queue internal review</button>
      </section>}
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
    </> : <form key={formRevision} onSubmit={save}>
      {!!(prefill ? prefill.confirmationNeeds : draft?.confirmationNeeds)?.length && <aside className="confirmation-needs" aria-label="Ask the venue">
        <b>Keep confirmation needs in this private draft</b>
        {(prefill ? prefill.confirmationNeeds : draft?.confirmationNeeds)?.map(need => <label key={need}><input type="checkbox" name="confirmationNeed" value={need} defaultChecked /> {need}</label>)}
        <p>Uncheck any item before saving. These labels remain unverified and private unless you separately consent to internal review. They are never shared with venue owners.</p>
      </aside>}
      <div className="preferences-grid">
        <label>Catalogue venue
          <select name="accountVenueId" required value={venues.some(venue => venue.id === venueChoice) ? venueChoice : ''} onChange={event => setVenueChoice(event.target.value)}>
            <option value="" disabled>Choose an approved venue</option>
            {venues.map(venue => <option value={venue.id} key={venue.id}>{venue.name}, {venue.city} (general max {venue.capacity})</option>)}
          </select>
        </label>
        <label>Account event date<input type="date" name="accountEventDate" min={getLocalDateString()} required defaultValue={prefill ? prefill.eventDateHint : draft?.eventDate} /></label>
        <label>Account guest count<input type="number" name="accountGuestCount" min={1} max={2147483647} step={1} required defaultValue={prefill ? prefill.guestCount || undefined : draft?.guestCount} /></label>
        <label>Requested layout<select name="accountLayout" defaultValue={prefill?.layout ?? draft?.layout ?? 'UNSPECIFIED'}>
          <option value="UNSPECIFIED">Not specified</option><option value="STANDING">Standing</option><option value="BANQUET">Banquet tables</option>
        </select></label>
      </div>
      {hasNext && <button type="button" className="button-outline" disabled={busy} onClick={() => void handle(async () => {
        const next = await client.venues(page + 1,hosted)
        setVenues(prev => [...prev, ...next.content.filter(venue => !prev.some(existing => existing.id === venue.id))])
        setPage(page + 1)
        setHasNext(next.hasNext)
      })}>Show more catalogue venues</button>}
      {fit && <ul aria-label="Published venue facts">
        {fit.banquetCapacity != null && <li>Published banquet capacity: {fit.banquetCapacity}.</li>}
        {fit.standingCapacity != null && <li>Published standing capacity: {fit.standingCapacity}.</li>}
        {fit.outsideCateringPolicy && <li>Published outside catering: {fit.outsideCateringPolicy === 'ALLOWED' ? 'permitted; conditions may apply' : 'not permitted'}.</li>}
        {fit.outsideCateringPolicy === 'ALLOWED' && fit.cateringConditions && <li>{fit.cateringConditions}</li>}
      </ul>}
      <FitSources facts={fit} />
      <p>Missing details and availability stay unconfirmed. Saving does not reserve the venue.</p>
      <div className="planner-amenities">
        <label><input type="checkbox" name="accountCatering" defaultChecked={prefill?.outsideCateringRequired ?? draft?.outsideCateringRequired} /> Outside catering required</label>
        <label><input type="checkbox" name="accountConsent" required /> Save this private draft to my account</label>
      </div>
      <button type="submit" className="button-primary" disabled={busy}>Save to account</button>
      {draft && <button type="button" className="button-outline" disabled={busy} onClick={() => {setPrefill(undefined);setVenueChoice(draft.venueId);setEditing(false)}}>Cancel edits</button>}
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

function CatalogueShortlist({ onChoose, onReset }: { onChoose?: (brief: CatalogueBrief, venueId: string, confirmationNeeds: string[], match:CatalogueMatch) => void; onReset: () => void }) {
  const [result, setResult] = useState<{ brief: CatalogueBrief; rows: CatalogueMatch[]; uncertain?: CatalogueMatch[]; rankingNote?: string; confirmationNeeds: string[] } | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [description, setDescription] = useState('')
  const [fields, setFields] = useState(emptyCatalogueBrief)
  const [notes, setNotes] = useState<string[]>([])
  const [eventDateHint,setEventDateHint]=useState<string>()
  const [confirmationNeeds, setConfirmationNeeds] = useState<string[]>([])
  const [eventSuggestion, setEventSuggestion] = useState<string>()
  const [intentMessage, setIntentMessage] = useState('')
  const [useSemantic, setUseSemantic] = useState(false)
  const semanticSession = useRef<ReturnType<typeof createLocalSemanticSession> | null>(null)
  const mounted = useRef(false)
  useEffect(() => {
    mounted.current = true
    const stop = () => semanticSession.current?.dispose()
    const onVisibility = () => { if (document.visibilityState === 'hidden') stop() }
    window.addEventListener('pagehide', stop)
    document.addEventListener('visibilitychange', onVisibility)
    return () => {
      mounted.current = false
      stop()
      window.removeEventListener('pagehide', stop)
      document.removeEventListener('visibilitychange', onVisibility)
    }
  }, [])

  function updateFields(change: Partial<CatalogueBriefFields>) {
    onReset()
    setFields(previous => ({ ...previous, ...change }))
    setEventSuggestion(undefined); setIntentMessage('')
    setResult(null)
    setError('')
  }
  function parseDescription() {
    onReset()
    const parsed = parseCatalogueBrief(description)
    setFields(parsed.fields)
    setNotes(parsed.notes); setConfirmationNeeds(parsed.confirmationNeeds);setEventDateHint(parsed.eventDateHint); setEventSuggestion(undefined); setIntentMessage('')
    setResult(null)
    setError('')
  }
  async function interpretEvent() {
    if (busy || !useSemantic || !canSuggestEvent(description, fields.event) || document.visibilityState === 'hidden') return
    setBusy(true); setEventSuggestion(undefined); setIntentMessage('Reading event intent on this device…')
    try {
      const label = await suggestEvent(semanticSession.current ??= createLocalSemanticSession(), description)
      if (!mounted.current) return
      setEventSuggestion(label)
      setIntentMessage(label ? 'Suggested event type. Review it before applying.' : 'No clear AI suggestion. Choose an event type or search all events.')
    } finally { if (mounted.current) setBusy(false) }
  }
  async function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    if(!isUsState(fields.state)){setError('Choose a US state before searching.');return}
    onReset()
    const brief: CatalogueBrief = {
      city: fields.city, ...(fields.state ? {state:fields.state} : {}), guestCount: Number(fields.guests), layout: fields.layout,
      outsideCateringRequired: fields.outsideCateringRequired,
      event: fields.event, space: fields.space, amenities: fields.amenities, ...(eventDateHint?{eventDateHint}:{}),
      ...(fields.budgetUsd ? {budgetUsdCents:usdCents(fields.budgetUsd)??0} : {}),
    }
    setBusy(true)
    setError('')
    setResult(null)
    try {
      if (description.trim()) {
        try {
          const pool = await api!.candidates(brief)
          if (!mounted.current) return
          const semantic = useSemantic ? await localSemanticScores(
            semanticSession.current ??= createLocalSemanticSession(), positiveRankingText(description), pool.candidates) : undefined
          if (!mounted.current) return
          const {matches: rows, uncertain} = rankCatalogueSections(description, pool.candidates, semantic?.scores)
          const ranking = semantic ? 'Local AI and keyword relevance' : useSemantic ? 'AI unavailable; keyword relevance' : 'Keyword relevance'
          setResult({ brief, rows, uncertain, confirmationNeeds, rankingNote: `${ranking} among ${pool.candidates.length} eligible candidates.${pool.truncated ? ' More eligible venues exist beyond this bounded pool; narrow the filters and search again.' : ''} Relevance is not verified fit.${semantic ? ` Reused ${pool.candidates.length - semantic.computedCandidates} cached venue embeddings.` : ''}` })
          return
        } catch {
          const rows = await api!.shortlist(brief)
          setResult({ brief, rows, confirmationNeeds, rankingNote: 'Expanded search unavailable; showing the standard shortlist.' })
          return
        }
      }
      const rows = await api!.shortlist(brief)
      setResult({ brief, rows, confirmationNeeds })
    } catch (error) {
      setError(errorMessage(error, 'Could not load the shortlist. Try again; no sample results were substituted.'))
    } finally {
      setBusy(false)
    }
  }
  return <div className="catalogue-shortlist">
    <h3>{hosted ? 'Search the venue catalogue' : 'Search the preview catalogue'}</h3>
    <p>No sign-in required. {hosted ? 'Search approved catalogue records.' : 'Search actual approved backend records, not sample IDs.'} Known conflicts are excluded; missing details and availability stay unconfirmed.</p>
    <label className="catalogue-description">Describe your event (optional)
      <textarea rows={3} maxLength={CATALOGUE_BRIEF_LIMIT} value={description} disabled={busy}
        onChange={event => { onReset(); const value=event.target.value; setDescription(value); const parsed=parseCatalogueBrief(value); setFields(parsed.fields); setNotes(parsed.notes); setConfirmationNeeds(parsed.confirmationNeeds);setEventDateHint(parsed.eventDateHint); setEventSuggestion(undefined); setIntentMessage(''); setResult(null); setError('') }}
        placeholder="Corporate event in Austin, TX for 80 guests with banquet tables, outside catering and Wi-Fi" />
    </label>
    <button className="button-outline" type="button" onClick={parseDescription} disabled={busy || !description.trim()}>Reset filters from description</button>
    <p>Review the requirements below. Explicit details are interpreted as you type; local AI can suggest an event type when the wording is less clear. Your description stays on your device.</p>
    {localSemanticEnabled && <label className="catalogue-description"><input type="checkbox" checked={useSemantic} disabled={busy}
      onChange={event => { if (!event.target.checked) semanticSession.current?.dispose(); setUseSemantic(event.target.checked); setEventSuggestion(undefined); setIntentMessage(''); setResult(null); onReset() }} /> Optional local AI ranking and event suggestions (English; first use downloads about 39 MB; no description leaves your device)</label>}
    {useSemantic && canSuggestEvent(description, fields.event) && <div className="intent-suggestion">
      <button type="button" className="button-outline" disabled={busy} onClick={() => void interpretEvent()}>Suggest event type with AI</button>
      {intentMessage && <p role="status">{intentMessage}</p>}
      {eventSuggestion && <div><button type="button" className="button-primary" disabled={busy} onClick={() => updateFields({event:eventSuggestion})}>Use {eventSuggestion}</button>
        <button type="button" className="button-outline" disabled={busy} onClick={() => {setEventSuggestion(undefined);setIntentMessage('Suggestion dismissed. No event filter was applied.')}}>Dismiss</button></div>}
    </div>}
    {description.trim() && <div className="requirement-summary" aria-label="Current selected requirements">
      {[fields.state && [fields.city, fields.state].filter(Boolean).join(', '), fields.guests && fields.guests+' guests', fields.event, eventDateHint&&'Review date '+eventDateHint, fields.budgetUsd && 'Maximum $'+fields.budgetUsd, fields.layout==='BANQUET'?'Banquet seating':fields.layout==='STANDING'?'Standing':'', fields.space, fields.outsideCateringRequired?'Outside catering':'', ...fields.amenities].filter(Boolean).map((label,i) => <span key={i}>{label}</span>)}
    </div>}
    {notes.length > 0 && <ul aria-label="Details to review">{notes.map(note => <li key={note}>{note}</li>)}</ul>}
    <form onSubmit={search}>
      <fieldset className="catalogue-filter-fields" disabled={busy}>
        <legend>Review search filters</legend>
        <div className="preferences-grid">
          <label>US state<select name="shortlistState" required value={fields.state} onChange={event=>updateFields({state:event.target.value as UsState|''})}><option value="">Select state</option>{Object.entries(usStates).map(([code,name])=><option key={code} value={code}>{name} ({code})</option>)}</select></label>
          <label>City (optional)<input name="shortlistCity" maxLength={100} value={fields.city} onChange={event => updateFields({ city: event.target.value })} /></label>
          <label>Shortlist guest count<input name="shortlistGuests" type="number" min={1} max={10000} required value={fields.guests} onChange={event => updateFields({ guests: event.target.value })} /></label>
          <label>Maximum total budget (USD, optional)<input name="shortlistBudgetUsd" type="number" min={0.01} max={10000000} step={0.01} value={fields.budgetUsd} onChange={event => updateFields({ budgetUsd: event.target.value })} /></label>
          <label>Shortlist layout<select name="shortlistLayout" value={fields.layout} onChange={event => updateFields({ layout: event.target.value as EnquiryLayout })}>
            <option value="UNSPECIFIED">Not specified</option><option value="STANDING">Standing</option><option value="BANQUET">Banquet tables</option>
          </select></label>
          <label>Event type<select name="shortlistEvent" value={fields.event} onChange={event => updateFields({ event: event.target.value })}>
            <option value="">Any event</option>{catalogueEvents.map(event => <option key={event}>{event}</option>)}
          </select></label>
          <label>Setting<select name="shortlistSpace" value={fields.space} onChange={event => updateFields({ space: event.target.value as CatalogueBriefFields['space'] })}>
            <option value="">Any setting</option><option value="indoor">Indoor</option><option value="outdoor">Outdoor</option>
          </select></label>
        </div>
        <div className="planner-amenities"><label><input type="checkbox" name="shortlistCatering" checked={fields.outsideCateringRequired} onChange={event => updateFields({ outsideCateringRequired: event.target.checked })} /> Search for outside catering</label></div>
        <div className="planner-amenities" role="group" aria-label="Required listed amenities">{catalogueAmenities.map(item => <label key={item}><input type="checkbox" checked={fields.amenities.includes(item)} onChange={event => updateFields({ amenities: event.target.checked ? [...fields.amenities, item] : fields.amenities.filter(value => value !== item) })} /> {item}</label>)}</div>
        <p>These filters determine eligibility. The description also helps rank eligible venues; an AI event suggestion is not applied unless you accept it. A USD budget excludes only current verified minimum spend above it. Unknown minimums remain; final total, exact dates and availability require venue confirmation.</p>
        <button className="button-primary" disabled={busy} type="submit">{busy ? 'Searching…' : 'Search catalogue'}</button>
      </fieldset>
    </form>
    {error && <p role="alert">{error}</p>}
    {result && <div aria-live="polite">
      <p>{(result.rows.length + (result.uncertain?.length ?? 0)) ? `Showing ${result.rows.length + (result.uncertain?.length ?? 0)} candidate venues for ${[result.brief.city.trim(),result.brief.state].filter(Boolean).join(', ')}. Published fit details rank ahead of unresolved or conditional ones.` : 'No approved venue matches the selected search filters.'}</p>
      {result.rankingNote && <p>{result.rankingNote}</p>}
      {!!result.confirmationNeeds.length && <aside className="confirmation-needs" aria-label="Ask the venue">
        <b>Ask the venue</b><ul>{result.confirmationNeeds.map(need => <li key={need}>{need}</li>)}</ul>
        <p>These needs are not confirmed by the search. You can retain selected confirmation labels in a private draft; they are not shared with venue owners.</p>
      </aside>}
      {!result.rows.some(row=>!needsCatalogueConfirmation(row)) && <p>No candidate has all requested fit details confirmed in this shortlist.</p>}
      {[{title:'No known mismatch for applied filters',rows:result.rows.filter(row=>!needsCatalogueConfirmation(row))}, {title:'Needs confirmation',rows:result.uncertain ?? result.rows.filter(row=>needsCatalogueConfirmation(row))}].map(group=>group.rows.length>0 && <section key={group.title} aria-label={group.title}>
      <h4>{group.title}</h4>{group.title==='Needs confirmation' && <p>Other eligible options. Requested fit is unresolved; confirm before proceeding.</p>}
      {group.rows.map(row => <article key={row.venueId} className="catalogue-result">
        <h4>{row.name}</h4>
        <p>{row.city}, {row.state} · General capacity {row.generalCapacity}</p>
        <p><b>{needsCatalogueConfirmation(row) ? 'Requested details need confirmation' : 'No known mismatch for the applied filters'}</b></p>
        <ul>{[...catalogueListingNotes(row), ...draftFitNotes(result.brief, row.facts)].map(note => <li key={note}>{note}</li>)}</ul>
        <FitSources facts={row.facts} />
        {row.budgetFloor && httpsSource(row.budgetFloor.sourceUrl) && <p>Minimum reviewed {formatLocalDate(row.budgetFloor.reviewedOn)}. <a href={httpsSource(row.budgetFloor.sourceUrl)!} target="_blank" rel="noreferrer">Minimum spend source</a>.</p>}
        {onChoose && <button className="button-outline" type="button" onClick={() => onChoose(result.brief, row.venueId, result.confirmationNeeds,row)}>{hosted?'View '+row.name:'Use '+row.name+' for a draft'}</button>}
      </article>)}
      </section>)}
    </div>}
  </div>
}

function OwnerShare({ token, reference, disabled, signOut }: { token: string; reference: string; disabled: boolean; signOut: (expired?: boolean) => void }) {
  const [recipient, setRecipient] = useState<OwnerRecipient | null>(null)
  const [checked, setChecked] = useState(false)
  const [consent, setConsent] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function run(action: () => Promise<void>) {
    if (busy || disabled) return
    setBusy(true); setError(''); setConsent(false)
    try { await action() } catch (e) {
      setRecipient(null); setChecked(false)
      if (e instanceof AccountApiError && e.status === 401) signOut(true)
      else setError('Owner sharing could not be confirmed. Refresh before retrying.')
    } finally { setBusy(false) }
  }
  const client = api!
  const blocked = disabled || busy
  return <section aria-label="Optional verified owner sharing">
    <h3>Optional venue-owner review</h3>
    <p>Separate permission is needed to let the independently verified venue-owner account view this event's venue, date, guest count, layout and catering requirement. Your name, contact details and private draft are not shared. No notification or reservation is made.</p>
    <button type="button" className="button-outline" disabled={blocked} onClick={() => void run(async () => {
      setRecipient(await client.ownerRecipient(token, reference)); setChecked(true)
    })}>Check verified recipient</button>
    {checked && !recipient && <p role="status">No currently eligible verified recipient. You can still revoke any earlier owner access below.</p>}
    {recipient && <>
      <p role="status"><b>{recipient.venueName} · {recipient.businessName}</b>{recipient.sharedAt ? ' · Owner access enabled' : ' · Not shared'}</p>
      {!recipient.sharedAt && <>
        <label><input type="checkbox" disabled={blocked} checked={consent} onChange={e => setConsent(e.target.checked)} /> I allow this verified venue-owner account to view only these event details.</label>
        <button type="button" className="button-primary" disabled={blocked || !consent} onClick={() => void run(async () => {
          setRecipient(await client.shareWithOwner(token, reference, recipient.verificationId, consent))
        })}>Allow owner review</button>
      </>}
    </>}
    <button type="button" className="button-outline" disabled={blocked} onClick={() => void run(async () => {
      await client.revokeOwnerShare(token, reference); setRecipient(null); setChecked(false)
      setError('Owner access revoked. Check the recipient again if you want to share.')
    })}>Revoke owner access</button>
    {error && <p role="status">{error}</p>}
  </section>
}
