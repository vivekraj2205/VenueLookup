import type { EnquiryLayout } from './account-enquiry.ts'

// These are the public API's supported listing values, not sample venue data.
const events = [
  ['Birthday', /\bbirthday\b/i],
  ['Wedding', /\bwedding\b/i],
  ['Baby Shower', /\bbaby shower\b/i],
  ['Corporate Event', /\b(?:corporate event|corporate gathering|conference|(?:team|office|corporate) offsite)\b/i],
  ['Engagement', /\bengagement\b/i],
  ['Private Party', /\bprivate party\b/i],
  ['Photoshoot', /\bphoto[ -]?shoot\b/i],
  ['Workshop', /\bworkshop\b/i],
] as const

const amenities = [
  ['Parking', /\bparking\b/i],
  ['Kitchen', /\bkitchen\b/i],
  ['Wi-Fi', /\bwi[ -]?fi\b/i],
  ['Pool', /\bpool\b/i],
  ['Wheelchair access', /\bwheelchair(?: access(?:ible)?)?\b/i],
  ['Outdoor space', /\boutdoor space\b/i],
  ['Air conditioning', /\b(?:air conditioning|a\/c)\b/i],
  ['Tables & chairs', /\b(?:tables (?:and|&) chairs|chairs (?:and|&) tables)\b/i],
  ['Sound system', /\bsound system\b/i],
  ['Pet friendly', /\bpet[ -]friendly\b/i],
  ['Near airport', /\bnear (?:the )?airport\b/i],
] as const

export const catalogueEvents = events.map(([label]) => label)
export const catalogueAmenities = amenities.map(([label]) => label)
export const CATALOGUE_BRIEF_LIMIT = 600

export type CatalogueBriefFields = {
  city: string
  guests: string
  budgetInr: string
  layout: EnquiryLayout
  outsideCateringRequired: boolean
  event: string
  space: '' | 'indoor' | 'outdoor'
  amenities: string[]
}

export const emptyCatalogueBrief = (): CatalogueBriefFields => ({
  city: '', guests: '', budgetInr: '', layout: 'UNSPECIFIED', outsideCateringRequired: false,
  event: '', space: '', amenities: [],
})

/**
 * Conservative, offline extraction. No raw text leaves the browser or gets
 * persisted. The caller must display the extracted fields for review; it
 * must not fetch or save on parse alone.
 */
export function parseCatalogueBrief(raw: string): { fields: CatalogueBriefFields; notes: string[] } {
  const fields = emptyCatalogueBrief()
  const notes: string[] = []
  if (raw.length > CATALOGUE_BRIEF_LIMIT) {
    return { fields, notes: ['The description is too long. Shorten it or enter the filters manually.'] }
  }
  const text = raw.trim()
  // City is not limited to the demo catalogue. Require an explicit “in …”
  // phrase with clear boundaries; never assume a city from an unknown phrase.
  const locations = [...text.matchAll(/\bin\s+([\p{L}\p{M}][\p{L}\p{M} .’'-]{0,99}?)(?=\s+(?:for|with|on|under|below|near|within|budget|seating|around|at)\b|[,;.!?\n]|$)/giu)]
  const maybeCity = locations.length === 1 ? locations[0][1].trim() : ''
  if (maybeCity && !/\b(?:or|and|between)\b/i.test(maybeCity)) fields.city = maybeCity
  if (!fields.city) notes.push('Enter the exact catalogue city. Nearby/radius searches are not supported.')
  if (/\bnear\b/i.test(text)) notes.push('Distance and nearby-location requirements need confirmation.')

  const counts = [...text.matchAll(/\b(\d+(?:,\d{3})*)\s*(?:guests?|people|attendees|persons?|friends and family)\b/gi)]
  if (counts.length === 1 && !/\b\d[\d,]*\s*(?:[-–—]|to|or|and)\s*\d[\d,]*\s*(?:guests?|people|attendees|persons?|friends and family)\b/i.test(text)) {
    const value = Number(counts[0][1].replaceAll(',', ''))
    const prefix = text.slice(0, counts[0].index)
    if (Number.isSafeInteger(value) && value >= 1 && value <= 10000 && !/[\d.,-]$/.test(prefix)) fields.guests = String(value)
  }
  if (!fields.guests) notes.push('Enter one guest count between 1 and 10,000.')

  // Scope of exclusions and alternatives is not reliable with simple keyword
  // rules. Prefer manual review to treating optional/negative features as hard filters.
  const uncertain = /\b(?:no|not|without|optional|either|or|prefer(?:red)?|maybe)\b|don['’]t/i.test(text)
  if (uncertain) {
    notes.push('Exclusions, alternatives or optional preferences were detected. Select only the requirements you want to filter.')
  } else {
    const eventMatches = events.filter(([, pattern]) => pattern.test(text))
    if (eventMatches.length === 1) fields.event = eventMatches[0][0]
    else if (eventMatches.length > 1) notes.push('More than one event type was mentioned. Choose the required event type.')
    const seated = /\b(?:banquet(?: tables| seating)?|seated dinner|seated banquet|dinner seating)\b/i.test(text)
    const standing = /\b(?:standing(?: reception| event)?|cocktail reception)\b/i.test(text)
    const otherLayout = /\b(?:theat(?:er|re)|classroom|boardroom|seated reception|seated guests)\b/i.test(text)
    if (seated !== standing && !otherLayout) fields.layout = seated ? 'BANQUET' : 'STANDING'
    if ((seated && standing) || otherLayout) notes.push('Layout needs clarification. The catalogue supports banquet tables or standing.')
    fields.outsideCateringRequired = /\b(?:outside|external|own) cater(?:ing|ers?)\b/i.test(text)
    // An indoor room may also have outdoor space. Do not conflate the two.
    const indoor = /\bindoor(?:s)?\b/i.test(text)
    const outdoor = /\boutdoor(?:s)?\b(?!\s+space)/i.test(text)
    if (indoor !== outdoor) fields.space = indoor ? 'indoor' : 'outdoor'
    else if (indoor && outdoor) notes.push('Both indoor and outdoor were mentioned. Choose a setting if required.')
    fields.amenities = amenities.filter(([, pattern]) => pattern.test(text)).map(([label]) => label)
  }
  // Only a clearly marked, single maximum total INR amount is extracted.
  // Do not convert other currencies, per-person/hour rates, ranges or bare numbers.
  const budgetMention = /[$₹€£]|\b(?:budget|price|cost|under|below|INR|USD|EUR|GBP|rupees?)\b|\b\d+(?:[.,]\d+)*\s*(?:k|lakhs?|lacs?|crores?)\b/i.test(text)
  if (budgetMention) {
    const money = /(?:₹|\bINR\b)\s*([0-9][0-9,]*(?:\.\d+)?)(?:\s*(k|lakhs?|lacs?|crores?)\b)?|\b([0-9][0-9,]*(?:\.\d+)?)(?:\s*(k|lakhs?|lacs?|crores?)\b)?\s*(?:rupees?|INR)\b/gi
    const matches = [...text.matchAll(money)]
    if (matches.length === 1 && !/[$€£]|\b(?:USD|EUR|GBP|or|between|per|hourly|daily|each|prefer|maybe|not|plus|taxes|excluding)\b/i.test(text)) {
      const match = matches[0]
      const before = text.slice(0, match.index).trimEnd()
      const after = text.slice(match.index + match[0].length)
      const rawAmount = (match[1] ?? match[3]).replace(/,$/,"")
      const unit = (match[2] ?? match[4] ?? '').toLowerCase()
      const validGrouping = /^\d+(?:\.\d+)?$|^\d{1,3}(?:,\d{3})+(?:\.\d+)?$|^\d{1,2}(?:,\d{2})+,\d{3}(?:\.\d+)?$/.test(rawAmount)
      const multiplier = unit === 'k' ? 1000 : /^la[ck]/.test(unit) ? 100000 : unit.startsWith('crore') ? 10000000 : 1
      const amount = Number(rawAmount.replaceAll(',', '')) * multiplier
      if (validGrouping && /\b(?:under|below|within|up to|budget(?: of)?)\s*:?$/i.test(before) &&
          // Reject unrecognized suffixes and ranges rather than treating a
          // partial amount (e.g. "₹50 million") as fifty rupees.
          /^(?:\s*(?:$|[,;.!?](?!\s*\d)|(?:with|for|on|in|including|total|max|maximum)\b))/i.test(after) &&
          Number.isSafeInteger(amount) && amount >= 1 && amount <= 1000000000) fields.budgetInr=String(amount)
    }
    if (fields.budgetInr) notes.push('Review the maximum INR budget. Only venues with a current independently reviewed minimum above it are excluded; final total remains unknown.')
    else notes.push('Budget is not filtered from this text. Enter one maximum total in INR below if intended; no currency conversion or estimated price is used.')
  }
  return { fields, notes }
}
