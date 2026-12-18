import { assessEnquiryFit } from '../src/business/enquiry-fit.ts'
import { createEnquiryDraft, readEnquiryDraft } from '../src/business/enquiry-draft.ts'
import { assessVenueFacts, detectPilotRequirements } from '../src/business/venue-facts.ts'
import assert from 'node:assert/strict'
import test from 'node:test'
import {
  canCreateDemoBooking,
  canManageDemoBooking,
  canModerateDemoListing,
  canSimulatePayment,
  canTransitionBooking,
  validateBookingRequest,
  validateVenueListing,
} from '../src/business/booking.ts'
import { addLocalDays, formatLocalDate, getDefaultBookingDate, getLocalDateString, isValidLocalDate } from '../src/business/local-date.ts'
import { estimateBooking, filterVenues, scoreVenueMatch, sortVenues } from '../src/business/venue-search.ts'
import { initialBookings, initialVenues } from '../src/data.ts'

test('venue search applies amenities to the supplied criteria and excludes unapproved listings', () => {
  const found = filterVenues(initialVenues, {
    city: 'Austin',
    guests: 60,
    budget: 900,
    space: 'indoor',
    required: ['Kitchen'],
  })

  assert.deepEqual(found.map((venue) => venue.id).sort(), ['v1', 'v3'])
  assert.equal(filterVenues(initialVenues, { required: ['Pool'] }).some((venue) => venue.id === 'v13'), false)
  assert.deepEqual(filterVenues(initialVenues, { required: ['missing amenity'] }), [])
})

test('estimated booking costs compare hourly and daily venues on the same total-cost basis', () => {
  const glasshouse = initialVenues.find((venue) => venue.id === 'v1')!
  const garden = initialVenues.find((venue) => venue.id === 'v2')!
  const ballroom = initialVenues.find((venue) => venue.id === 'v8')!

  assert.deepEqual(estimateBooking(glasshouse), { base: 720, cleaning: 85, service: 58, discount: 72, total: 791 })
  assert.equal(estimateBooking(garden).total, 1435)
  assert.deepEqual(sortVenues([garden, ballroom, glasshouse], 'price-low').map((venue) => venue.id), ['v1', 'v8', 'v2'])
  assert.deepEqual(filterVenues([glasshouse], { budget: 790 }), [])
  assert.deepEqual(filterVenues([glasshouse], { budget: 791 }).map((venue) => venue.id), ['v1'])
})

test('match scores include only supplied criteria and explain every scored criterion', () => {
  const venue = initialVenues.find((item) => item.id === 'v1')!
  const noPreferences = scoreVenueMatch(venue, {})
  assert.deepEqual(noPreferences, { score: null, reasons: [] })

  const match = scoreVenueMatch(venue, {
    city: 'Austin',
    event: 'Baby Shower',
    guests: 60,
    budget: 900,
    space: 'indoor',
    required: ['Kitchen', 'Parking'],
  })
  assert.equal(match.score, 100)
  assert.equal(match.reasons.length, 7)
  assert.ok(match.reasons.every((reason) => reason.matched))

  const mismatch = scoreVenueMatch(venue, { event: 'Wedding', space: 'outdoor', required: ['Pool'] })
  assert.equal(mismatch.score, 50)
  assert.deepEqual(mismatch.reasons.map((reason) => reason.matched), [true, false, false])
})

test('local date helpers keep calendar dates local and generate a valid next-day default', () => {
  const endOfYear = new Date(2026, 11, 31, 23, 45)
  assert.equal(getLocalDateString(endOfYear), '2026-12-31')
  assert.equal(addLocalDays(endOfYear, 1), '2027-01-01')
  assert.equal(getDefaultBookingDate(new Date(2026, 0, 31)), '2026-02-01')
  assert.equal(isValidLocalDate('2026-02-29'), false)
  assert.equal(isValidLocalDate('2028-02-29'), true)
  assert.equal(formatLocalDate('2026-12-08'), new Date(2026, 11, 8).toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' }))
})

test('booking and listing inputs reject invalid values', () => {
  const venue = initialVenues.find((item) => item.id === 'v1')!
  const base = { date: '2026-12-12', start: '16:00', end: '20:00', guests: 60, event: 'Birthday' }
  assert.equal(validateBookingRequest(venue, base, '2026-12-07'), null)
  assert.match(validateBookingRequest(venue, { ...base, end: '16:00' }, '2026-12-07') ?? '', /End time/)
  assert.match(validateBookingRequest(venue, { ...base, date: '2026-02-30' }, '2026-02-01') ?? '', /valid date/)
  assert.match(validateBookingRequest(venue, { ...base, guests: 81 }, '2026-12-07') ?? '', /Guest count/)

  const listing = { name: 'Cedar Hall', type: 'Studio', city: 'Austin', state: 'TX', address: '1 Main St', price: 100, capacity: 50, description: 'A flexible event space.' }
  assert.equal(validateVenueListing(listing), null)
  assert.match(validateVenueListing({ ...listing, price: Number.NaN }) ?? '', /hourly price/)
})

test('booking and listing actions reject invalid demo-role transitions', () => {
  const pending = initialBookings.find((booking) => booking.status === 'PENDING')!
  const accepted = { ...pending, status: 'ACCEPTED' as const }
  const customerBooking = { ...pending, customerEmail: 'alex@demo.com' }
  const ownerBooking = { ...pending, ownerId: 'owner-1' }
  const pendingListing = initialVenues.find((venue) => venue.status === 'PENDING')!

  assert.equal(canTransitionBooking(ownerBooking, 'ACCEPTED', 'OWNER'), true)
  assert.equal(canTransitionBooking(accepted, 'REJECTED', 'OWNER'), false)
  assert.equal(canTransitionBooking(customerBooking, 'CANCELLED', 'CUSTOMER'), true)
  assert.equal(canTransitionBooking(customerBooking, 'ACCEPTED', 'CUSTOMER'), false)
  assert.equal(canManageDemoBooking(pending, 'CUSTOMER'), true)
  assert.equal(canManageDemoBooking(pending, 'OWNER'), false)
  assert.equal(canCreateDemoBooking('CUSTOMER'), true)
  assert.equal(canCreateDemoBooking('OWNER'), false)
  assert.equal(canCreateDemoBooking('ADMIN'), false)
  assert.equal(canSimulatePayment({ ...accepted, customerEmail: 'alex@demo.com' }, 'CUSTOMER'), true)
  assert.equal(canSimulatePayment({ ...accepted, customerEmail: 'alex@demo.com', payment: 'SUCCEEDED' }, 'CUSTOMER'), false)
  assert.equal(canModerateDemoListing(pendingListing, 'APPROVED', 'ADMIN'), true)
  assert.equal(canModerateDemoListing(pendingListing, 'APPROVED', 'CUSTOMER'), false)
})

test('free-text shortlist distinguishes known filters from unverified requirements', async () => {
  const { parseVenueBrief, SHORTLIST_LIMIT } = await import('../src/business/venue-brief.ts')
  const parsed = parseVenueBrief('Office offsite in Austin for 80 guests, under $2k, with indoor seating, outside catering, parking, and no pool.')
  assert.equal(parsed.city, 'Austin')
  assert.equal(parsed.guests, '80')
  assert.equal(parsed.budget, '2000')
  assert.equal(parsed.event, 'Corporate Event')
  assert.equal(parsed.space, 'indoor')
  assert.deepEqual(parsed.required, ['Parking'])
  assert.ok(parsed.unverified.includes('Outside catering policy'))
  assert.ok(parsed.unverified.includes('Exclusions or optional features'))
  assert.equal(SHORTLIST_LIMIT, 5)
})

test('shortlist handles unsupported currencies and conflicting space preferences without guessing', async () => {
  const { parseVenueBrief } = await import('../src/business/venue-brief.ts')
  const brief = parseVenueBrief('In Hyderabad, indoor or outdoor for 1200 attendees, under £2,500, wi-fi optional.')
  assert.equal(brief.city, '')
  assert.equal(brief.space, '')
  assert.equal(brief.guests, '1200')
  assert.equal(brief.budget, '')
  assert.deepEqual(brief.required, [])
  assert.ok(brief.unverified.includes('Budget in a currency other than USD'))
  assert.ok(brief.unverified.includes('Location not detected in the demo catalog'))
})

test('venue facts exclude known seated and catering mismatches, not unknowns', () => {
  const need = detectPilotRequirements('seated dinner for 70 guests with outside catering')
  assert.deepEqual(need, { seated: true, outsideCatering: true })
  assert.equal(assessVenueFacts('v1', '70', { seated: true, outsideCatering: false }).excludes, true)
  assert.equal(assessVenueFacts('v1', '60', { seated: true, outsideCatering: false }).excludes, false)
  assert.equal(assessVenueFacts('v1', '20', need).excludes, true)
  assert.equal(assessVenueFacts('v2', '70', need).provisional, false)
  assert.equal(assessVenueFacts('v2', '', need).provisional, true)
  assert.equal(assessVenueFacts('v3', '70', need).excludes, false)
  assert.equal(assessVenueFacts('v3', '70', need).provisional, true)
  assert.equal(assessVenueFacts('v2', '70', need).verification, 'No real-world verification date')
  assert.equal(detectPilotRequirements('dinner without outside catering').outsideCatering, false)
})


test('enquiry draft requires explicit consent and valid structured details', () => {
  const input = { venueId: 'v2', eventDate: '2026-12-20', guestCount: '45', agreed: true }
  const today = '2026-12-18'
  const reference = 'VL-DEMO'
  assert.deepEqual(createEnquiryDraft(input, today, reference), {
    draft: { reference, venueId: 'v2', eventDate: '2026-12-20', guestCount: 45 },
  })
  for (const change of [
    { agreed: false }, { venueId: '' }, { eventDate: '2026-12-17' }, { eventDate: '2027-02-29' },
    { guestCount: '' }, { guestCount: '0' }, { guestCount: '1.5' }, { guestCount: '1e2' },
  ]) assert.ok('error' in createEnquiryDraft({ ...input, ...change }, today, reference))
})

test('enquiry draft reloads only well-formed, allowed fields', () => {
  const record = { reference: 'VL-DEMO', venueId: 'v2', eventDate: '2026-12-20', guestCount: 45 }
  assert.deepEqual(readEnquiryDraft(JSON.stringify({ ...record, extra: 'ignored' })), record)
  for (const value of [null, '', '{', '[]', 'true', JSON.stringify({ ...record, guestCount: -1 })]) {
    assert.equal(readEnquiryDraft(value), null)
  }
})

test('editing an enquiry rechecks demo venue capacity and preserves uncertainty', () => {
  const requirements = { seated: true, outsideCatering: true }
  const garden = { id: 'v2', capacity: 120 }
  const fitError = (fit: ReturnType<typeof assessEnquiryFit>) => 'error' in fit ? fit.error : ''
  assert.deepEqual(assessEnquiryFit(garden, 70, requirements), { provisional: false })
  assert.match(fitError(assessEnquiryFit(garden, 110, requirements)), /Seats 100/)
  assert.match(fitError(assessEnquiryFit(garden, 121, requirements)), /exceeds/)
  assert.deepEqual(assessEnquiryFit({ id: 'v3', capacity: 65 }, 40, requirements), { provisional: true })
  assert.equal(readEnquiryDraft(JSON.stringify({ reference: 'VL-TEST', venueId: 'v3', eventDate: '2026-12-20', guestCount: 40, provisional: true }))?.provisional, true)
})
