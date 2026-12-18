import { assessVenueFacts, type PilotRequirements } from './venue-facts.ts'

export function assessEnquiryFit(
  venue: { id: string; capacity: number },
  guestCount: number,
  requirements: PilotRequirements,
): { error: string } | { provisional: boolean } {
  if (guestCount > venue.capacity) {
    return { error: 'This guest count exceeds the demo venue capacity. Update your search to find another venue.' }
  }
  const facts = assessVenueFacts(venue.id, String(guestCount), requirements)
  if (facts.excludes) {
    return { error: 'This venue does not fit the edited enquiry. ' + facts.seated + '. ' + facts.catering + '. Update your search or choose another venue.' }
  }
  return { provisional: facts.provisional }
}
