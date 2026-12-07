import { categories, type Venue } from '../data.ts'

export const ESTIMATED_HOURLY_BOOKING_HOURS = 4
export const CLEANING_FEE = 85
export const SERVICE_FEE_RATE = 0.08

export type VenueSearchCriteria = {
  city?: string
  event?: string
  guests?: string | number
  budget?: string | number
  space?: '' | 'indoor' | 'outdoor'
  required?: string[]
}

export type VenueSort = 'recommended' | 'price-low' | 'price-high' | 'rating'

export type BookingEstimate = {
  base: number
  cleaning: number
  service: number
  discount: number
  total: number
}

export type MatchReason = {
  label: string
  matched: boolean
}

export type VenueMatch = {
  score: number | null
  reasons: MatchReason[]
}

export function estimateBooking(venue: Venue, durationHours = ESTIMATED_HOURLY_BOOKING_HOURS): BookingEstimate {
  if (!Number.isFinite(venue.price) || venue.price <= 0) {
    throw new RangeError('Venue price must be a positive number')
  }
  if (!Number.isFinite(durationHours) || durationHours <= 0) {
    throw new RangeError('Booking duration must be a positive number')
  }
  const discountPercent = venue.discount ?? 0
  if (!Number.isFinite(discountPercent) || discountPercent < 0 || discountPercent > 100) {
    throw new RangeError('Venue discount must be between 0 and 100')
  }

  const base = venue.pricing === 'day' ? venue.price : Math.round(venue.price * durationHours)
  const cleaning = CLEANING_FEE
  const service = Math.round(base * SERVICE_FEE_RATE)
  const discount = Math.round(base * discountPercent / 100)
  return { base, cleaning, service, discount, total: base + cleaning + service - discount }
}

export function supportsEvent(venue: Venue, event: string): boolean {
  switch (event) {
    case 'Wedding':
      return venue.capacity >= 40 && venue.amenities.includes('Parking')
    case 'Corporate Event':
    case 'Workshop':
      return venue.amenities.includes('Wi-Fi')
    case 'Photoshoot':
      return /studio|loft|garden|estate|creative/i.test(venue.type) || venue.amenities.includes('Outdoor space')
    default:
      return categories.some((category) => category.name === event)
  }
}

function numericPreference(value: string | number | undefined): { provided: boolean; valid: boolean; value: number } {
  const provided = value !== undefined && String(value).trim() !== ''
  const parsed = Number(value)
  return { provided, valid: !provided || (Number.isFinite(parsed) && parsed > 0), value: parsed }
}

export function filterVenues(venues: Venue[], criteria: VenueSearchCriteria): Venue[] {
  const guests = numericPreference(criteria.guests)
  const budget = numericPreference(criteria.budget)
  if (!guests.valid || !budget.valid) return []

  const city = criteria.city?.trim().toLowerCase()
  const event = criteria.event?.trim()
  const required = (criteria.required ?? []).filter((name) => name.trim() !== '')
  return venues.filter((venue) => {
    if (venue.status !== 'APPROVED') return false
    if (city && !`${venue.city} ${venue.state}`.toLowerCase().includes(city)) return false
    if (guests.provided && venue.capacity < guests.value) return false
    if (budget.provided && estimateBooking(venue).total > budget.value) return false
    if (event && !supportsEvent(venue, event)) return false
    if (criteria.space === 'indoor' && !venue.indoor) return false
    if (criteria.space === 'outdoor' && venue.indoor) return false
    return required.every((name) => venue.amenities.includes(name))
  })
}

export function sortVenues(venues: Venue[], sort: VenueSort): Venue[] {
  const result = [...venues]
  if (sort === 'price-low') return result.sort((a, b) => estimateBooking(a).total - estimateBooking(b).total)
  if (sort === 'price-high') return result.sort((a, b) => estimateBooking(b).total - estimateBooking(a).total)
  if (sort === 'rating') return result.sort((a, b) => b.rating - a.rating)
  return result.sort((a, b) => Number(b.verified) - Number(a.verified) || b.rating - a.rating)
}

export function scoreVenueMatch(venue: Venue, criteria: VenueSearchCriteria): VenueMatch {
  const reasons: Array<MatchReason & { weight: number }> = []
  const addReason = (weight: number, label: string, matched: boolean) => reasons.push({ weight, label, matched })

  const city = criteria.city?.trim()
  if (city) {
    const matches = `${venue.city} ${venue.state}`.toLowerCase().includes(city.toLowerCase())
    addReason(20, matches ? `Located in ${venue.city}, ${venue.state}` : `Not in ${city}`, matches)
  }

  const event = criteria.event?.trim()
  if (event) {
    const matches = supportsEvent(venue, event)
    addReason(20, matches ? `Venue details fit ${event}` : `Venue details do not fit ${event}`, matches)
  }

  const guests = numericPreference(criteria.guests)
  if (guests.provided) {
    const matches = guests.valid && venue.capacity >= guests.value
    addReason(20, matches ? `Capacity ${venue.capacity} fits ${guests.value} guests` : `Capacity ${venue.capacity} is below ${criteria.guests} guests`, matches)
  }

  const budget = numericPreference(criteria.budget)
  if (budget.provided) {
    const estimate = budget.valid ? estimateBooking(venue).total : Number.POSITIVE_INFINITY
    const matches = estimate <= budget.value
    addReason(20, matches ? `Estimated booking total $${estimate} is within budget` : `Estimated booking total ${Number.isFinite(estimate) ? `$${estimate}` : 'is unavailable'} exceeds budget`, matches)
  }

  if (criteria.space) {
    const matches = criteria.space === 'indoor' ? venue.indoor : !venue.indoor
    addReason(10, matches ? `${criteria.space === 'indoor' ? 'Indoor' : 'Outdoor'} space` : `Not ${criteria.space}`, matches)
  }

  const required = (criteria.required ?? []).filter((name) => name.trim() !== '')
  if (required.length) {
    const weight = 10 / required.length
    required.forEach((name) => {
      const matches = venue.amenities.includes(name)
      addReason(weight, matches ? `Has ${name}` : `Missing ${name}`, matches)
    })
  }

  if (!reasons.length) return { score: null, reasons: [] }
  const totalWeight = reasons.reduce((sum, reason) => sum + reason.weight, 0)
  const earnedWeight = reasons.reduce((sum, reason) => sum + (reason.matched ? reason.weight : 0), 0)
  return {
    score: Math.round(earnedWeight / totalWeight * 100),
    reasons: reasons.map(({ label, matched }) => ({ label, matched })),
  }
}
