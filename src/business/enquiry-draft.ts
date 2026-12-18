import { isValidLocalDate } from './local-date.ts'

export const ENQUIRY_DRAFT_KEY = 'venue-lookup-enquiry-draft-v1'

export type EnquiryDraft = {
  reference: string
  venueId: string
  eventDate: string
  guestCount: number
  provisional?: boolean
}

export function createEnquiryDraft(
  input: { venueId: string; eventDate: string; guestCount: string; agreed: boolean },
  today: string,
  reference: string,
): { draft: EnquiryDraft } | { error: string } {
  if (!input.venueId) return { error: 'Choose a venue from the shortlist.' }
  if (!isValidLocalDate(input.eventDate) || input.eventDate < today) {
    return { error: 'Choose today or a future event date.' }
  }
  const guestCount = Number(input.guestCount)
  if (!/^\d+$/.test(input.guestCount) || !Number.isSafeInteger(guestCount) || guestCount < 1) {
    return { error: 'Enter a positive whole number of guests.' }
  }
  if (!input.agreed) return { error: 'Confirm that you want to save this draft in this browser.' }
  return { draft: { reference, venueId: input.venueId, eventDate: input.eventDate, guestCount } }
}

export function readEnquiryDraft(value: string | null): EnquiryDraft | null {
  try {
    if (!value) return null
    const candidate: unknown = JSON.parse(value)
    if (!candidate || typeof candidate !== 'object') return null
    const { reference, venueId, eventDate, guestCount, provisional } = candidate as Partial<EnquiryDraft>
    if (typeof reference !== 'string' || !reference || typeof venueId !== 'string' || !venueId ||
        typeof eventDate !== 'string' || !isValidLocalDate(eventDate) ||
        typeof guestCount !== 'number' || !Number.isSafeInteger(guestCount) || guestCount < 1) return null
    return { reference, venueId, eventDate, guestCount, ...(typeof provisional === 'boolean' ? { provisional } : {}) }
  } catch {
    return null
  }
}
