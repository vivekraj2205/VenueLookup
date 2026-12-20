import { useState, type FormEvent } from 'react'
import { createEnquiryDraft, ENQUIRY_DRAFT_KEY, readEnquiryDraft } from './business/enquiry-draft'
import { formatLocalDate, getLocalDateString } from './business/local-date'

import { assessEnquiryFit } from './business/enquiry-fit'
import type { PilotRequirements } from './business/venue-facts'

type VenueOption = { id: string; name: string; capacity: number }

export function EnquiryDraftPanel({ venues, allVenues, suggestedGuests, requirements }: {
  venues: VenueOption[]; allVenues: VenueOption[]; suggestedGuests: string; requirements: PilotRequirements
}) {
  const [draft, setDraft] = useState(() => {
    try { return readEnquiryDraft(localStorage.getItem(ENQUIRY_DRAFT_KEY)) } catch { return null }
  })
  const [guestInput, setGuestInput] = useState<string | null>(null)
  const [error, setError] = useState('')
  if (!venues.length && !draft) return null
  const today = getLocalDateString()
  const saveDraft = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setError('')
    const fields = new FormData(event.currentTarget)
    const venueId = String(fields.get('venueId') ?? '')
    try {
      const result = createEnquiryDraft({
        venueId: venues.some(venue => venue.id === venueId) ? venueId : '',
        eventDate: String(fields.get('eventDate') ?? ''),
        guestCount: String(fields.get('guestCount') ?? ''),
        agreed: fields.get('agreed') === 'on',
      }, today, 'VL-' + globalThis.crypto.randomUUID().slice(0, 8).toUpperCase())
      if ('error' in result) { setError(result.error); return }
      const venue = venues.find(candidate => candidate.id === result.draft.venueId)
      if (!venue) { setError('Choose a venue from the shortlist.'); return }
      const fit = assessEnquiryFit(venue, result.draft.guestCount, requirements)
      if ('error' in fit) { setError(fit.error); return }
      const next = { ...result.draft, provisional: fit.provisional }
      localStorage.setItem(ENQUIRY_DRAFT_KEY, JSON.stringify(next))
      setDraft(next)
      setGuestInput(null)
    } catch {
      setError('This browser could not save the draft. Nothing was sent.')
    }
  }

  const clearDraft = () => {
    setError('')
    try {
      localStorage.removeItem(ENQUIRY_DRAFT_KEY)
      setDraft(null)
    } catch {
      setError('This browser could not remove the draft.')
    }
  }

  return <section className="preferences-panel" aria-labelledby="enquiry-draft-title">
    <div>
      <div className="eyebrow">LOCAL DEMO</div>
      <h2 id="enquiry-draft-title">Venue enquiry draft</h2>
      <p>Only your venue, event date, and guest count are saved in this browser. Nothing is sent to the venue. This is not a booking.</p>
    </div>
    {draft ? <>
      <p role="status"><b>Draft saved · {draft.reference}</b> · {allVenues.find(venue => venue.id === draft.venueId)?.name ?? 'Previously selected venue'} · {formatLocalDate(draft.eventDate)} · {draft.guestCount} guests{draft.provisional && ' · Requested details still need confirmation'}</p>
      <button type="button" className="button-outline" onClick={clearDraft}>Delete draft</button>
    </> : <form onSubmit={saveDraft}>
      <div className="preferences-grid">
        <label>Venue<select name="venueId" required defaultValue=""><option disabled value="">Choose a shortlisted venue</option>{venues.map(venue => <option value={venue.id} key={venue.id}>{venue.name}</option>)}</select></label>
        <label>Event date<input name="eventDate" type="date" min={today} required /></label>
        <label>Guest count<input name="guestCount" type="number" min={1} step={1} required value={guestInput ?? suggestedGuests} onChange={event => setGuestInput(event.target.value)} /></label>
      </div>
      <div className="planner-amenities"><label><input type="checkbox" name="agreed" required /> Save this draft on this device</label></div>
      <button className="button-primary" type="submit">Save enquiry draft</button>
    </form>}
    {error && <p role="alert">{error}</p>}
  </section>
}
