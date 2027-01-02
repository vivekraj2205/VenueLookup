import { AccountApiError, accountApiOrigin, catalogueSearchParams, createAccountEnquiryApi, draftFitNotes, httpsSource, knownFitConflict, reviewStatusText } from '../src/business/account-enquiry.ts'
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

test('account preview requires a secure configured origin outside loopback', () => {
  assert.equal(accountApiOrigin(), null)
  assert.equal(accountApiOrigin('http://localhost:8080'), 'http://localhost:8080')
  assert.equal(accountApiOrigin('http://venue.example'), null)
  assert.equal(accountApiOrigin('https://venue.example/'), 'https://venue.example')
  assert.equal(accountApiOrigin('https://venue.example/path'), null)
})

test('account drafts reject local IDs and unconsented saves; approved UUID requests preserve requirements', async () => {
  const requests: { url: string; init?: RequestInit }[] = []
  const venueId = 'abb17f32-8d19-4d15-9a90-2376b5f62cf0'
  const fields = { venueId, eventDate: '2030-01-05', guestCount: 30, layout: 'BANQUET' as const, outsideCateringRequired: true, confirmationNeeds: ['food or refreshments'] }
  const api = createAccountEnquiryApi('https://venue.example', async (input, init) => {
    requests.push({ url: String(input), init })
    return init?.method === 'PUT' ? Response.json({ reference: 'ref', ...fields }) : new Response(null, { status: 404 })
  })
  await assert.rejects(api.save('token', fields, false), AccountApiError)
  await assert.rejects(api.save('token', {...fields, confirmationNeeds: ['free text']}, true), AccountApiError)
  await assert.rejects(api.save('token', {...fields, confirmationNeeds: ['food or refreshments','food or refreshments']}, true), AccountApiError)
  await assert.rejects(api.save('token', { ...fields, venueId: 'v1' }, true), AccountApiError)
  assert.equal(requests.length, 0)
  assert.deepEqual(await api.save('token', fields, true), { reference: 'ref', ...fields })
  assert.equal(requests[0].url, 'https://venue.example/api/v1/enquiry-draft')
  assert.equal(new Headers(requests[0].init?.headers).get('Authorization'), 'Bearer token')
  assert.equal(requests[0].init?.redirect, 'error')
  assert.deepEqual(JSON.parse(String(requests[0].init?.body)), { ...fields, agreedToSave: true })
  assert.equal(await api.get('other-token'), null)
})

test('a reopened account draft never confirms layout, catering or availability from general capacity', () => {
  assert.deepEqual(draftFitNotes({ layout: 'BANQUET', outsideCateringRequired: true }), [
    'Banquet seating capacity is unconfirmed.',
    'Outside catering is unconfirmed.',
    'Availability is unconfirmed. No reservation has been made.',
  ])
  assert.equal(draftFitNotes({ layout: 'STANDING', outsideCateringRequired: false })[0], 'Standing capacity is unconfirmed.')
})

test('published venue facts constrain the requested layout without inventing availability', () => {
  const facts = {
    banquetCapacity: 24, standingCapacity: 65, capacitySourceUrl: 'https://example.test/venue',
    outsideCateringPolicy: null, cateringSourceUrl: null, reviewedOn: '2026-12-20',
  }
  const draft = { venueId: 'id', eventDate: '2030-02-03', guestCount: 30,
    layout: 'BANQUET' as const, outsideCateringRequired: true }
  assert.match(knownFitConflict(draft, facts) ?? '', /capacity is 24/)
  assert.equal(knownFitConflict({ ...draft, layout: 'STANDING' }, facts), null)
  assert.match(knownFitConflict({ ...draft, layout: 'STANDING' }, { ...facts, outsideCateringPolicy: 'NOT_ALLOWED' }) ?? '', /does not allow/)
  assert.match(draftFitNotes(draft, facts)[0], /exceeds that limit/)
  assert.match(draftFitNotes(draft, facts)[1], /catering is unconfirmed/)
  assert.match(draftFitNotes(draft, facts)[2], /No reservation/)
  assert.equal(httpsSource('javascript:alert(1)'), null)
  assert.equal(httpsSource('https://example.test/venue'), facts.capacitySourceUrl)
})

test('catalogue request limits and encodes ordinary city names, and search sends no credentials', async () => {
  const input = { city: " O'Fallon ", guestCount: 30, layout: 'BANQUET' as const, outsideCateringRequired: true }
  const query = catalogueSearchParams(input)
  assert.equal(query.get('city'), "O'Fallon")
  assert.equal(query.get('layout'), 'BANQUET')
  assert.throws(() => catalogueSearchParams({ ...input, guestCount: 10001 }), AccountApiError)
  assert.throws(() => catalogueSearchParams({ ...input, city: ' '.repeat(101) }), AccountApiError)
  let requested = false
  const api = createAccountEnquiryApi('https://venue.example', async (url, init) => {
    requested = true
    assert.equal(new URL(String(url)).pathname, '/api/v1/venues/shortlist')
    assert.equal(new URL(String(url)).searchParams.get('city'), "O'Fallon")
    assert.equal(init?.credentials, 'omit')
    assert.equal(new Headers(init?.headers).has('Authorization'), false)
    return Response.json([])
  })
  assert.deepEqual(await api.shortlist(input), [])
  assert.equal(requested, true)
})

test('conditional catering is shown as text without turning it into a hard rejection', () => {
  const draft = { venueId: 'abc', eventDate: '2030-01-01', guestCount: 200, layout: 'BANQUET' as const, outsideCateringRequired: true }
  const condition = 'Insurance certificates due 30 days before the event.'
  const facts = {
    banquetCapacity: 230, standingCapacity: null, capacitySourceUrl: 'https://example.test/seating',
    outsideCateringPolicy: 'ALLOWED' as const, cateringSourceUrl: 'https://example.test/policy',
    cateringConditions: condition, reviewedOn: '2026-12-22',
  }
  assert.equal(knownFitConflict(draft, facts), null)
  assert.ok(draftFitNotes(draft, facts).includes(condition))
  assert.match(knownFitConflict({ ...draft, guestCount: 231 }, facts) ?? '', /230/)
  assert.match(draftFitNotes({ ...draft, layout: 'STANDING' }, facts)[0], /unconfirmed/)
  assert.ok(!draftFitNotes({ ...draft, outsideCateringRequired: false }, facts).includes(condition))
})

test('catalogue text extraction is independent of the sample city list and does not imply verified price', async () => {
  const { parseCatalogueBrief } = await import('../src/business/catalogue-brief.ts')
  const parsed = parseCatalogueBrief('Corporate conference in Austin, TX for 120 guests with banquet tables, outside catering, indoor space, Wi-Fi and parking, under $500.')
  assert.deepEqual(parsed.fields, {
    city: 'Austin', state:'TX', guests: '120', budgetUsd:'500.00', layout: 'BANQUET', outsideCateringRequired: true,
    event: 'Corporate Event', space: 'indoor', amenities: ['Parking', 'Wi-Fi'],
  })
  assert.ok(parsed.notes.some(note => note.includes('final total remains unknown')))
  assert.deepEqual(parseCatalogueBrief("Wedding in O'Fallon for 1,200 guests").fields.city, "O'Fallon")
  assert.equal(parseCatalogueBrief('Dinner for 100 guests').fields.city, '')
  assert.equal(parseCatalogueBrief('Reception in Austin for 12.5 guests').fields.guests, '')
  assert.equal(parseCatalogueBrief('Reception in Austin for 80–100 guests').fields.guests, '')
  assert.equal(parseCatalogueBrief('Reception in Austin for 10001 guests').fields.guests, '')
  assert.equal(parseCatalogueBrief('x'.repeat(601)).fields.guests, '')
})

test('catalogue extraction does not silently convert exclusions and conflicting options into required filters', async () => {
  const { parseCatalogueBrief } = await import('../src/business/catalogue-brief.ts')
  const parsed = parseCatalogueBrief('Party in Dallas or Austin for 80 guests, no pool, outside catering optional, indoor or outdoor.')
  assert.equal(parsed.fields.city, '')
  assert.equal(parsed.fields.guests, '80')
  assert.equal(parsed.fields.space, '')
  assert.equal(parsed.fields.outsideCateringRequired, false)
  assert.deepEqual(parsed.fields.amenities, [])
  assert.ok(parsed.notes.some(note => note.includes('Exclusions')))
  const outdoor = parseCatalogueBrief('Birthday in Dallas for 80 guests with indoor room and outdoor space.')
  assert.equal(outdoor.fields.space, 'indoor')
  assert.deepEqual(outdoor.fields.amenities, ['Outdoor space'])
  assert.equal(parseCatalogueBrief('Workshop in Dallas for 30 guests with classroom seating').fields.layout, 'UNSPECIFIED')
})

test('catalogue structured filters are canonical, encoded and verified against matched API fields', async () => {
  const { catalogueListingNotes } = await import('../src/business/account-enquiry.ts')
  const brief = { city: 'Hyderabad', guestCount: 120, layout: 'BANQUET' as const,
    outsideCateringRequired: true, event: 'Corporate Event', space: 'indoor' as const, amenities: ['Parking', 'Wi-Fi'] }
  const params = catalogueSearchParams(brief)
  assert.equal(params.get('event'), 'Corporate Event')
  assert.equal(params.get('space'), 'indoor')
  assert.deepEqual(params.getAll('amenities'), ['Parking', 'Wi-Fi'])
  assert.throws(() => catalogueSearchParams({ ...brief, amenities: ['unknown'] }), AccountApiError)
  assert.throws(() => catalogueSearchParams({ ...brief, event: 'unknown' }), AccountApiError)
  const row = { venueId: 'abb17f32-8d19-4d15-9a90-2376b5f62cf0', name: 'Example', city: 'Hyderabad', state: 'TG',
    generalCapacity: 150, facts: null, needsConfirmation: true, matchedEvent: brief.event, matchedSpace: brief.space,
    matchedAmenities: brief.amenities }
  const api = createAccountEnquiryApi('https://venue.example', async (url, init) => {
    const query = new URL(String(url)).searchParams
    assert.deepEqual(query.getAll('amenities'), ['Parking', 'Wi-Fi'])
    assert.equal(query.has('description'), false)
    assert.equal(query.has('q'), false)
    assert.equal(init?.credentials, 'omit')
    return Response.json([row])
  })
  assert.deepEqual(await api.shortlist(brief), [row])
  assert.ok(catalogueListingNotes(row).some(note => note.includes('Parking, Wi-Fi')))
  assert.ok(catalogueListingNotes(row).some(note => note.includes('not independently verified')))
  const staleApi = createAccountEnquiryApi('https://venue.example', async () => Response.json([{ ...row, matchedAmenities: null }]))
  await assert.rejects(staleApi.shortlist(brief), AccountApiError)
})

test('internal review handoff uses separate explicit consent, exact snapshot and stable retry key', async () => {
  const draft = {reference:'11111111-1111-4111-8111-111111111111',venueId:'22222222-2222-4222-8222-222222222222',
    eventDate:'2027-01-15',guestCount:60,layout:'BANQUET' as const,outsideCateringRequired:true,confirmationNeeds:['food or refreshments']}
  const key = '33333333-3333-4333-8333-333333333333'
  const requests: {url: string; method?: string; body?: string; auth?: string|null}[] = []
  const api = createAccountEnquiryApi('https://api.example.org', async (input, init) => {
    requests.push({url:String(input),method:init?.method,body:init?.body as string,auth:new Headers(init?.headers).get('Authorization')})
    if(init?.method==='DELETE')return new Response(null,{status:204})
    return new Response(JSON.stringify({...draft, status:'PENDING_REVIEW'}),{status:200})
  })
  await assert.rejects(api.queueReview('test-token',draft,key,false), AccountApiError)
  await assert.rejects(api.queueReview('test-token',draft,'invalid',true), AccountApiError)
  assert.equal(requests.length,0)
  await api.queueReview('test-token',draft,key,true)
  await api.queueReview('test-token',draft,key,true)
  assert.deepEqual(requests[0],requests[1])
  assert.equal(requests[0].url,'https://api.example.org/api/v1/enquiry-review')
  assert.equal(requests[0].auth,'Bearer test-token')
  assert.deepEqual(JSON.parse(requests[0].body!),{requestKey:key,draftReference:draft.reference,
    venueId:draft.venueId,eventDate:draft.eventDate,guestCount:draft.guestCount,layout:draft.layout,
    outsideCateringRequired:true,confirmationNeeds:draft.confirmationNeeds,agreedToInternalReview:true})
  await api.withdrawReview('test-token',draft.reference)
  assert.equal(requests.at(-1)?.method,'DELETE')
})


test('internal review reports dispositions without treating them as venue approval', async () => {
  const reference = '11111111-1111-4111-8111-111111111111'
  for (const status of ['PENDING_REVIEW','CHECKED','NEEDS_CONFIRMATION'] as const) {
    const api = createAccountEnquiryApi('https://api.example.org', async () => Response.json({reference,status}))
    assert.equal((await api.review('token'))?.status,status)
    assert.ok(reviewStatusText(status).length > 0)
  }
  const stale = createAccountEnquiryApi('https://api.example.org', async () => Response.json({reference,status:'APPROVED'}))
  await assert.rejects(stale.review('token'), AccountApiError)
  const withdrawn = createAccountEnquiryApi('https://api.example.org', async () => new Response(null,{status:404}))
  assert.equal(await withdrawn.review('token'),null)
})

test('owner sharing binds explicit consent to the independently verified recipient and permits revocation', async () => {
  const reference = '11111111-1111-4111-8111-111111111111'
  const verificationId = '22222222-2222-4222-8222-222222222222'
  const recipient = {verificationId,venueName:'Example hall',businessName:'Example venue owner',sharedAt:null}
  const requests: {method?: string; body?: string; url: string; token?: string|null}[] = []
  const api = createAccountEnquiryApi('https://api.example.org', async (url, init) => {
    requests.push({method:init?.method, body:init?.body as string, url:String(url), token:new Headers(init?.headers).get('Authorization')})
    if(init?.method==='DELETE') return new Response(null,{status:204})
    return Response.json({...recipient,sharedAt:init?.method==='PUT'?'2026-12-24T00:00:00Z':null})
  })
  await assert.rejects(api.shareWithOwner('token',reference,verificationId,false),AccountApiError)
  await assert.rejects(api.shareWithOwner('token',reference,'bad-id',true),AccountApiError)
  assert.equal(requests.length,0)
  assert.deepEqual(await api.ownerRecipient('token',reference),recipient)
  await api.shareWithOwner('token',reference,verificationId,true)
  assert.deepEqual(JSON.parse(requests[1].body!),{verificationId,agreedToOwnerReview:true})
  assert.equal(requests[1].token,'Bearer token')
  assert.equal(requests[1].url,'https://api.example.org/api/v1/enquiry-review/'+reference+'/owner-sharing')
  await api.revokeOwnerShare('token',reference)
  assert.equal(requests[2].method,'DELETE')
  const absent = createAccountEnquiryApi('https://api.example.org',async()=>new Response(null,{status:404}))
  assert.equal(await absent.ownerRecipient('token',reference),null)
})

test('customer deletion requires reauthentication and explicit permanent consent', async () => {
  const calls: {url:string;body:string;method?:string;auth:string|null}[] = []
  const api = createAccountEnquiryApi('https://api.example.org', async (url,init) => {
    calls.push({url:String(url),body:String(init?.body),method:init?.method,auth:new Headers(init?.headers).get('Authorization')})
    return new Response(null,{status:204})
  })
  await assert.rejects(api.deleteAccount('token','test-password',false),AccountApiError)
  await assert.rejects(api.deleteAccount('token','',true),AccountApiError)
  assert.equal(calls.length,0)
  await api.deleteAccount('token','test-password',true)
  assert.deepEqual(calls,[{url:'https://api.example.org/api/v1/auth/me/delete',body:JSON.stringify({password:'test-password',confirmPermanentDeletion:true}),method:'POST',auth:'Bearer token'}])
})

test('hosted pilot accepts only a credential-free HTTPS API origin', async () => {
  const { hostedPilotOrigin } = await import('../src/business/account-enquiry.ts')
  assert.equal(hostedPilotOrigin('https://api.example.org/'), 'https://api.example.org')
  for(const invalid of [undefined,'http://127.0.0.1:8080','https://user:secret@api.example.org','https://api.example.org/api','https://api.example.org/?key=secret','https://api.example.org/#bad']) {
    assert.equal(hostedPilotOrigin(invalid),null)
  }
})

test('customer signup sends only necessary fields and requires explicit consent', async () => {
  const calls: {url:string;body:string;auth:string|null;credentials?:RequestCredentials}[]=[]
  const api=createAccountEnquiryApi('https://api.example.org',async(url,init)=>{
    calls.push({url:String(url),body:String(init?.body),auth:new Headers(init?.headers).get('Authorization'),credentials:init?.credentials})
    return Response.json({user:{role:'CUSTOMER'},accessToken:'test-token'},{status:201})
  })
  for(const [password,consent] of [['a-strong-test-password',false],['short',true],['é'.repeat(37),true]] as const) {
    await assert.rejects(api.register('person@example.test',password,'Test Planner',consent,'a'.repeat(64)),AccountApiError)
  }
  await assert.rejects(api.register('person@example.test','a-strong-test-password','Test Planner',true,'invalid'),AccountApiError)
  assert.equal(calls.length,0)
  assert.equal(await api.register(' person@example.test ','a-strong-test-password',' Test Planner ',true,'a'.repeat(64)),'test-token')
  assert.deepEqual(calls,[{url:'https://api.example.org/api/v1/auth/register',body:JSON.stringify({email:'person@example.test',password:'a-strong-test-password',displayName:'Test Planner',role:'CUSTOMER',invitationCode:'a'.repeat(64)}),auth:null,credentials:'omit'}])
  const wrongRole=createAccountEnquiryApi('https://api.example.org',async()=>Response.json({user:{role:'OWNER'},accessToken:'test-token'}))
  await assert.rejects(wrongRole.register('person@example.test','a-strong-test-password','Test Planner',true,'a'.repeat(64)),AccountApiError)
})

test('operator recovery sends code and password only in HTTPS request body', async () => {
  const calls: {url:string;body:string;auth:string|null;credentials?:RequestCredentials}[]=[]
  const api=createAccountEnquiryApi('https://api.example.org',async(url,init)=>{
    calls.push({url:String(url),body:String(init?.body),auth:new Headers(init?.headers).get('Authorization'),credentials:init?.credentials})
    return new Response(null,{status:204})
  })
  await assert.rejects(api.recover('bad','replacement-password'),AccountApiError)
  await assert.rejects(api.recover('a'.repeat(64),'short'),AccountApiError)
  await assert.rejects(api.recover('a'.repeat(64),'é'.repeat(40)),AccountApiError)
  assert.equal(calls.length,0)
  await api.recover('a'.repeat(64),'replacement-password')
  assert.deepEqual(calls,[{url:'https://api.example.org/api/v1/auth/recover',body:JSON.stringify({code:'a'.repeat(64),newPassword:'replacement-password'}),auth:null,credentials:'omit'}])
})

test('catalogue brief warns on unverified shorthand prices without treating them as budget filters', async () => {
  const { parseCatalogueBrief } = await import('../src/business/catalogue-brief.ts')
  for (const budget of ['within 50k', '1.5 lakh', '2 lacs', '50000 rupees', '1 crore', '₹50,000']) {
    const result = parseCatalogueBrief('Wedding in Hyderabad for 100 guests, ' + budget)
    assert.equal(result.fields.guests, '100')
    assert.ok(result.notes.some(note => note.includes('Budget is not filtered')), budget)
  }
})

test('expanded candidate pool validates bounds, eligibility, and private request shape', async () => {
  const brief = {city:'Hyderabad', guestCount:60, layout:'BANQUET' as const, outsideCateringRequired:true}
  const match = {venueId:'abb17f32-8d19-4d15-9a90-2376b5f62cf0',name:'Room',city:'Hyderabad',state:'TG',generalCapacity:80,facts:null,needsConfirmation:true}
  const candidate = {match,relevanceText:'A quiet meeting room'}
  const valid = {candidates:[candidate],truncated:false}
  const api = createAccountEnquiryApi('https://venue.example', async (url, init) => {
    const parsed = new URL(String(url))
    assert.equal(parsed.pathname, '/api/v1/venues/shortlist/candidates')
    assert.equal(parsed.searchParams.get('city'),'Hyderabad')
    assert.equal(parsed.searchParams.has('description'),false)
    assert.equal(init?.credentials,'omit')
    assert.equal(new Headers(init?.headers).has('Authorization'),false)
    return Response.json(valid)
  })
  assert.deepEqual(await api.candidates(brief), valid)
  const wider = Array.from({length:90},(_,i)=>({...candidate,match:{...match,venueId:'00000000-0000-4000-8000-'+String(i).padStart(12,'0')}}))
  for (const truncated of [false,true]) {
    const result = await createAccountEnquiryApi('https://venue.example', async()=>Response.json({candidates:wider,truncated})).candidates(brief)
    assert.equal(result.candidates.length,90)
  }
  for (const bad of [
    {...valid,truncated:true}, {...valid,candidates:[candidate,candidate]},
    {...valid,candidates:[...wider,{...candidate,match:{...match,venueId:"11111111-1111-4111-8111-111111111111"}}]}, {...valid,candidates:[{...candidate,relevanceText:'x'.repeat(2163)}]},
    {...valid,candidates:[{...candidate,match:{...match,generalCapacity:59}}]},
    {...valid,candidates:[{...candidate,match:{...match,city:'Mumbai'}}]},
  ]) {
    await assert.rejects(createAccountEnquiryApi('https://venue.example', async () => Response.json(bad)).candidates(brief), AccountApiError)
  }
})

test('soft reranking never overrides confirmation tier, invents rows or trusts partial scores', async () => {
  const { rankCatalogueCandidates } = await import('../src/business/catalogue-rank.ts')
  const candidates = Array.from({length: 8}, (_, i) => ({
    match: {venueId:String(i),name:'Room '+i,city:'Hyderabad',state:'TG',generalCapacity:80,facts:null,needsConfirmation:i===7},
    relevanceText:i>=6 ? 'quiet strategy meeting' : 'dance banquet reception',
  }))
  const ids = (rows: ReturnType<typeof rankCatalogueCandidates>) => rows.map(row => row.venueId)
  assert.deepEqual(ids(rankCatalogueCandidates('quiet strategy', candidates)), ['6','0','1','2','3'])
  assert.deepEqual(ids(rankCatalogueCandidates('quiet strategy', candidates, [0,0,0,0,0,0,NaN,1])), ['6','0','1','2','3'])
  assert.deepEqual(ids(rankCatalogueCandidates('quiet strategy', candidates, [0,0,0,0,1,0,0,1])), ['4','6','0','1','2'])
  assert.deepEqual(ids(rankCatalogueCandidates('quiet strategy', candidates, [1])), ['6','0','1','2','3'])
})

test('bounded semantic session reuses a worker, rejects stale and malformed results, and disposes on idle', async (t) => {
  const { SemanticSession } = await import('../src/business/semantic-session.ts')
  t.mock.timers.enable({ apis: ['setTimeout'] })
  const ports: any[] = []
  const session = new SemanticSession(() => {
    const port = { onmessage: null, onerror: null, onmessageerror: null, last: null,
      terminated: false, postMessage(data: unknown) { this.last = data }, terminate() { this.terminated = true } }
    ports.push(port); return port as unknown as Worker
  }, { timeoutMs: 45, idleMs: 60, maxAgeMs: 300, maxRuns: 3 })
  const candidates = [{text:'hall'}]
  const first = session.score('test', candidates)
  const a = ports[0]
  a.onmessage({data:{requestId:a.last.requestId,scores:[0.5],computedCandidates:0}})
  assert.deepEqual(await first,{scores:[0.5],computedCandidates:0})
  const old = a.last.requestId
  const second = session.score('next',candidates)
  assert.equal(ports.length,1)
  a.onmessage({data:{requestId:old,scores:[1],computedCandidates:0}})
  a.onmessage({data:{requestId:a.last.requestId,scores:[0.2],computedCandidates:1}})
  assert.deepEqual(await second,{scores:[0.2],computedCandidates:1})
  t.mock.timers.tick(60); assert.equal(a.terminated,true)
  const third = session.score('failure',candidates)
  const b=ports[1]
  b.onmessage({data:{requestId:b.last.requestId,scores:[NaN],computedCandidates:0}})
  assert.equal(await third,undefined);assert.equal(b.terminated,true)
  const fourth=session.score('timeout',candidates)
  t.mock.timers.tick(45);assert.equal(await fourth,undefined);assert.equal(ports[2].terminated,true)
  const fifth=session.score('superseded',candidates)
  const sixth=session.score('latest',candidates)
  assert.equal(await fifth,undefined);assert.equal(ports[3].terminated,true)
  session.dispose();assert.equal(await sixth,undefined);assert.equal(ports[4].terminated,true)
})

test('explicit friends and family counts do not infer a range or alternative count', async () => {
  const { parseCatalogueBrief } = await import('../src/business/catalogue-brief.ts')
  assert.equal(parseCatalogueBrief('Dinner in Hyderabad for 35 friends and family').fields.guests,'35')
  assert.equal(parseCatalogueBrief('Dinner in Hyderabad for 35 to 50 friends and family').fields.guests,'')
  assert.equal(parseCatalogueBrief('Dinner in Hyderabad for 35 friends and family or 50 guests').fields.guests,'')
})

test('semantic session bounds worker request count and absolute lifetime', async (t) => {
  const { SemanticSession } = await import('../src/business/semantic-session.ts')
  t.mock.timers.enable({ apis: ['setTimeout'] })
  const ports: any[] = []
  const session = new SemanticSession(() => {
    const port = {onmessage:null,onerror:null,onmessageerror:null,last:null,terminated:false,
      postMessage(data:unknown){this.last=data},terminate(){this.terminated=true}}
    ports.push(port);return port as unknown as Worker
  }, {timeoutMs:45,idleMs:60,maxAgeMs:100,maxRuns:2})
  for (let i=0;i<2;i++) {
    const result=session.score('query',[{text:'hall'}])
    const p=ports[0]
    p.onmessage({data:{requestId:p.last.requestId,scores:[1],computedCandidates:0}})
    assert.ok(await result)
  }
  assert.equal(ports.length,1);assert.equal(ports[0].terminated,true)
  const result=session.score('query',[{text:'hall'}])
  ports[1].onmessage({data:{requestId:ports[1].last.requestId,scores:[1],computedCandidates:0}})
  assert.ok(await result)
  t.mock.timers.tick(55)
  const another=session.score('query',[{text:'hall'}])
  t.mock.timers.tick(45)
  assert.equal(await another,undefined);assert.equal(ports[1].terminated,true)
})

test('explicit maximum USD is conservative and integer cents preserve exact amounts', async () => {
  const {parseCatalogueBrief}=await import('../src/business/catalogue-brief.ts')
  const {usdCents}=await import('../src/business/us-market.ts')
  for(const [text,expected] of [['under $500.11','500.11'],['budget USD 1.5k','1500.00'],['within $1,000','1000.00'],['up to 25k US dollars','25000.00'],['budget $500k','500000.00'],['under $500, with parking','500.00']]){
    assert.equal(parseCatalogueBrief('Event in Austin, TX for 120 guests, '+text).fields.budgetUsd,expected,text)
  }
  for(const text of ['under 50k','budget INR 500','budget CAD $500','budget AU$500','under $50k or $60k','budget $500 per person','budget $10,00','budget $50–60k','budget $500/hour','budget $1.555','budget $0','not under $50000','budget $50 million','budget $50million','budget $50k+','budget $50k to 60k','budget $50,000 and 60k']){
    assert.equal(parseCatalogueBrief('Event in Austin, TX for 120 guests, '+text).fields.budgetUsd,'',text)
  }
  assert.equal(usdCents('49.99'),4999);assert.equal(usdCents('0.01'),1)
  for(const x of ['0.001','1e5','-1','10000000.01','12,34','₹50'])assert.equal(usdCents(x),null,x)
})

test('exact customer Florida brief extracts state, members and business meeting with unresolved needs visible',async()=>{
  const {parseCatalogueBrief}=await import('../src/business/catalogue-brief.ts')
  const p=parseCatalogueBrief('a business meeting event for all the investors around 15 members in florida, having amenities like snacks, pool, lunch, dinner, DJ, and some games')
  assert.deepEqual(p.fields,{city:'',state:'FL',guests:'15',budgetUsd:'',layout:'UNSPECIFIED',outsideCateringRequired:false,event:'Corporate Event',space:'',amenities:['Pool']})
  assert.ok(p.notes.some(n=>n.includes('food or refreshments')&&n.includes('DJ or live music')&&n.includes('games or activities')))
  assert.equal(parseCatalogueBrief('Meeting in Springfield for 15 attendees').fields.state,'')
  assert.equal(parseCatalogueBrief('Meeting in Springfield, IL for 15 attendees').fields.state,'IL')
  assert.equal(parseCatalogueBrief('Meeting in Springfield, MA for 15 attendees').fields.state,'MA')
  assert.equal(parseCatalogueBrief('Meeting in Florida for 15–20 members').fields.guests,'')
  assert.equal(parseCatalogueBrief('Meeting in Florida for 15 participants or 20 pax').fields.guests,'')
  assert.deepEqual(parseCatalogueBrief('Meeting in Florida for 15 members without pool').fields.amenities,[])
})

test('budget search sends only structured USD cents and state limit and rejects unconfirmed filter or contradictory rows', async () => {
  const brief={city:'',state:'FL' as const,guestCount:20,layout:'UNSPECIFIED' as const,outsideCateringRequired:false,budgetUsdCents:50000}
  const row={venueId:'abb17f32-8d19-4d15-9a90-2376b5f62cf0',name:'Room',city:'Miami',state:'FL',country:'US',generalCapacity:80,facts:null,needsConfirmation:false,budgetLimitUsdCents:50000,budgetFloor:null}
  assert.equal(catalogueSearchParams(brief).get('budgetUsdCents'),'50000')
  assert.equal(catalogueSearchParams(brief).get('state'),'FL')
  assert.throws(()=>catalogueSearchParams({...brief,state:undefined}),AccountApiError)
  assert.throws(()=>catalogueSearchParams({...brief,budgetUsdCents:0}),AccountApiError)
  assert.throws(()=>catalogueSearchParams({...brief,budgetUsdCents:1.5}),AccountApiError)
  let payload:unknown=[row]
  const api=createAccountEnquiryApi('https://example.test',async()=>new Response(JSON.stringify(payload),{status:200}))
  assert.deepEqual(await api.shortlist(brief),[row])
  for(const wrong of [{...row,state:'TX'},{...row,country:null},{...row,country:'IN'}]){payload=[wrong];await assert.rejects(api.shortlist(brief),AccountApiError)}
  payload=[{...row,budgetLimitUsdCents:undefined}]
  await assert.rejects(api.shortlist(brief),AccountApiError)
  const floor={minimumTotalUsdCents:50000,currency:'USD' as const,sourceUrl:'https://example.test/guide',reviewedOn:'2026-12-28'}
  payload=[{...row,budgetFloor:floor}]
  assert.equal((await api.shortlist(brief))[0].budgetFloor?.minimumTotalUsdCents,50000)
  payload=[{...row,budgetFloor:{...floor,minimumTotalUsdCents:50001}}]
  await assert.rejects(api.shortlist(brief),AccountApiError)
  payload=[{...row,budgetFloor:{...floor,sourceUrl:'https://example.test/private?token=x'}}]
  await assert.rejects(api.shortlist(brief),AccountApiError)
})

import { operatorOrigin, createOperatorApi, emptyReview, evidencePayload, publicSource, type Snapshot } from '../src/business/operator-catalogue.ts'
const operatorId='aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa'
const operatorListing={ownerProfileId:'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb',verifiedRecipientId:'cccccccc-cccc-cccc-cccc-cccccccccccc',name:'Synthetic Hall',address:'Test street',city:'Miami',state:'FL',country:'US',generalCapacity:80,updatedAt:'2026-12-28T00:00:00Z'}
const operatorSnapshot:Snapshot={listing:operatorListing,revision:null,floor:null}
test('operator accepts only configured exact HTTPS origin and safe source',()=>{
  assert.equal(operatorOrigin('https://operator.example.test','https://operator.example.test'),'https://operator.example.test')
  for(const origin of ['http://operator.example.test','https://evil.example.test','https://operator.example.test:8443'])assert.equal(operatorOrigin('https://operator.example.test',origin),null)
  for(const u of ['http://example.test','https://someone:secret@example.test','https://example.test/?token=secret','javascript:alert(1)'])assert.equal(publicSource(u),null)
  assert.equal(publicSource('https://example.test/source#page=2'),'https://example.test/source#page=2')
})
test('operator sends exact current revision, confirmed review and strict bounded evidence',()=>{
  const i={...emptyReview(),minimum:'500.00',budgetSource:'https://example.test/source',date:'2026-12-28'}
  assert.deepEqual(evidencePayload('budget-floor',operatorSnapshot,i,true,false),{expectedListing:operatorListing,expectedRevision:null,independentlyReviewed:true,withdraw:false,floor:{minimumTotalUsdCents:50000,currency:'USD' as const,sourceUrl:i.budgetSource,reviewedOn:i.date}})
  for(const value of ['0','-1','50.555','1000000001','5e4','₹50000'])assert.throws(()=>evidencePayload('budget-floor',operatorSnapshot,{...i,minimum:value},true,false))
  assert.throws(()=>evidencePayload('budget-floor',operatorSnapshot,i,false,false))
  assert.throws(()=>evidencePayload('budget-floor',{...operatorSnapshot,listing:{...operatorListing,verifiedRecipientId:null}},i,true,false))
  assert.throws(()=>evidencePayload('budget-floor',operatorSnapshot,i,true,true))
  assert.deepEqual(evidencePayload('budget-floor',{...operatorSnapshot,revision:operatorId,floor:{minimumTotalUsdCents:50000,currency:'USD' as const,sourceUrl:i.budgetSource,reviewedOn:i.date}},i,true,true),{expectedListing:operatorListing,expectedRevision:operatorId,independentlyReviewed:true,withdraw:true,floor:null})
  const fit:Snapshot={listing:operatorListing,revision:null,facts:null}
  const f={...emptyReview(),banquet:'60',capacitySource:'https://example.test/capacity',policy:'ALLOWED',cateringSource:'https://example.test/rules',conditions:'Insurance required',date:i.date}
  assert.deepEqual(evidencePayload('fit-facts',fit,f,true,false),{expectedListing:operatorListing,expectedRevision:null,independentlyReviewed:true,withdraw:false,facts:{banquetCapacity:60,standingCapacity:null,capacitySourceUrl:f.capacitySource,outsideCateringPolicy:'ALLOWED',cateringSourceUrl:f.cateringSource,cateringConditions:f.conditions,reviewedOn:f.date}})
  assert.throws(()=>evidencePayload('fit-facts',fit,{...f,banquet:'81'},true,false))
  assert.throws(()=>evidencePayload('fit-facts',fit,{...f,policy:'NOT_ALLOWED'},true,false))
})
test('operator client refuses nonadmin login, untrusted origins and automatic conflict retries',async()=>{
  let calls:{url:string,options:RequestInit}[]=[]
  let role='CUSTOMER'
  const request=async(url:RequestInfo|URL,options?:RequestInit)=>{
    calls.push({url:String(url),options:options!})
    if(String(url).endsWith('/login'))return Response.json({user:{role,id:operatorId},accessToken:'synthetic-token'})
    if(String(url).endsWith('/me'))return Response.json({role,id:operatorId})
    if(options?.method==='PUT')return Response.json({}, {status:409})
    return Response.json(operatorSnapshot)
  }
  assert.throws(()=>createOperatorApi('https://operator.example.test','https://wrong.example.test',request))
  const client=createOperatorApi('https://operator.example.test','https://operator.example.test',request)
  await assert.rejects(client.login('qa@example.test','test-only'),{status:403})
  role='OWNER';await assert.rejects(client.login('qa@example.test','test-only'),{status:403})
  role='ADMIN';const t=await client.login('qa@example.test','test-only')
  const s=await client.inspect(t,operatorId,'budget-floor')
  await assert.rejects(client.update(t,operatorId,'budget-floor',s,{...emptyReview(),minimum:'500.00',budgetSource:'https://example.test/source',date:'2026-12-28'},true,false),{status:409})
  assert.equal(calls.length,6)
  assert.equal(calls.filter(c=>c.options.method==='PUT').length,1)
  assert.equal(new Headers(calls[5].options.headers).get('authorization'),'Bearer synthetic-token')
  assert.equal(calls[5].options.cache,'no-store');assert.equal(calls[5].options.credentials,'omit');assert.equal(calls[5].options.redirect,'error')
  assert.equal(calls.every(c=>c.url.startsWith('https://operator.example.test/api/v1/')),true)
})

test('independently qualified clauses retain confirmed requirements without turning optional lists into filters',async()=>{
  const {parseCatalogueBrief}=await import('../src/business/catalogue-brief.ts')
  const base='Board meeting in Austin, TX for 15 guests; a pool is required'
  for(const suffix of ['', ' and parking is optional','; parking optional','; no parking','; either parking or kitchen','; projector required']){
    const p=parseCatalogueBrief(base+suffix)
    assert.equal(p.fields.event,'Corporate Event',suffix)
    assert.deepEqual(p.fields.amenities,['Pool'],suffix)
    assert.equal(p.fields.guests,'15')
  }
  for(const text of ['Pool and parking optional','No pool and parking','Pool or parking','Pool required; no pool','Not a pool','Pool and parking are preferred']){
    assert.deepEqual(parseCatalogueBrief(text).fields.amenities,[],text)
  }
  const p=parseCatalogueBrief('Board meeting in Austin, TX for 15 guests; pool required; A/V equipment, projector, snacks, DJ and games')
  assert.deepEqual(p.confirmationNeeds,['food or refreshments','DJ or live music','games or activities','A/V equipment or projector'])
  assert.deepEqual(p.fields.amenities,['Pool'])
})

test('local model event suggestions are bounded and cannot override explicit or ambiguous intent',async()=>{
  const {canSuggestEvent,eventFromScores,suggestEvent}=await import('../src/business/intent-suggestion.ts')
  const p=(await import('../src/business/event-prototypes.json',{with:{type:'json'}})).default
  const scores=p.map(x=>x.label==='Corporate Event'?0.6:0.2)
  assert.equal(eventFromScores(scores),'Corporate Event')
  assert.equal(eventFromScores(p.map(()=>0.6)),undefined)
  assert.equal(eventFromScores([0.7]),undefined)
  assert.equal(eventFromScores(p.map(()=>0.1)),undefined)
  assert.equal(eventFromScores(p.map(()=>NaN)),undefined)
  for(const text of ['Birthday or meeting','no party','optional workshop','undecided','', 'x'.repeat(601)])assert.equal(canSuggestEvent(text,''),false)
  assert.equal(canSuggestEvent('A strategy day with executives','Corporate Event'),false)
  const model={score:async()=>({scores,computedCandidates:0})} as unknown as import('../src/business/semantic-session.ts').SemanticSession
  assert.equal(await suggestEvent(model,'Annual budget planning with department directors'),'Corporate Event')
  assert.equal(await suggestEvent(model,'No workshop or meeting'),undefined)
})

test('public US venue browsing drops legacy prices, discounts, flags and external image URLs',async()=>{
  const {publicVenue,createAccountEnquiryApi}=await import('../src/business/account-enquiry.ts')
  const id='abb17f32-8d19-4d15-9a90-2376b5f62cf0'
  const fixture={id,name:'Synthetic venue',city:'Miami',state:'FL',country:'US',capacity:50,type:'Loft',address:'Test address',description:'Test',indoor:true,amenities:['Pool'],eventTypes:['Corporate Event'],price:99,discount:30,verified:true,image:'https://external.example/image.png'}
  const parsed=publicVenue(fixture,id)
  assert.equal(parsed.imagePath,null);assert.ok(!('price' in parsed));assert.ok(!('discount' in parsed));assert.ok(!('verified' in parsed))
  assert.throws(()=>publicVenue({...fixture,country:'IN'}))
  assert.throws(()=>publicVenue(fixture,'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa'))
  assert.throws(()=>publicVenue({...fixture,capacity:-1}))
  const requests:string[]=[]
  const api=createAccountEnquiryApi('https://example.test',async(url)=>{requests.push(String(url));return new Response(JSON.stringify(String(url).includes('/venues?')?{content:[fixture],hasNext:false}:fixture),{status:200})})
  assert.equal((await api.publicVenues()).content.length,1);assert.equal((await api.publicVenue(id))?.name,fixture.name)
  assert.ok(requests.every(x=>x.endsWith('country=US')))
})

test('unit words, meal requirements, launch and unsupported date/style/discount remain distinct',async()=>{
  const {parseCatalogueBrief}=await import('../src/business/catalogue-brief.ts')
  const p=parseCatalogueBrief('Product launch in Miami, FL for 14 members; lunch and dinner; 14 minutes; modern decor; discounts; January 14')
  assert.equal(p.fields.event,'Corporate Event');assert.equal(p.fields.guests,'14')
  for(const n of ['food or refreshments','event duration','decor or venue style','discount or promotional terms','event date or date range'])assert.ok(p.confirmationNeeds.includes(n))
  for(const q of ['14 minutes in Miami, FL','14 days in Miami, FL','Lunch and dinner in Miami, FL']){
    const actual=parseCatalogueBrief(q);assert.equal(actual.fields.guests,'');assert.equal(actual.fields.event,'')
  }
})

test('single explicit US calendar date is a review-only draft hint, never an availability filter',async()=>{
  const {parseCatalogueBrief}=await import('../src/business/catalogue-brief.ts')
  const {catalogueSearchParams}=await import('../src/business/account-enquiry.ts')
  for(const text of ['on 2027-02-14','on 2/14/2027']){
    const p=parseCatalogueBrief('Corporate event in Miami, FL for 14 guests '+text)
    assert.equal(p.eventDateHint,'2027-02-14')
    assert.ok(!catalogueSearchParams({city:'Miami',state:'FL',guestCount:14,layout:'UNSPECIFIED',outsideCateringRequired:false,eventDateHint:p.eventDateHint}).has('eventDateHint'))
  }
  for(const text of ['on 2027-02-30','on 2027-02-14 or 2027-02-15','next Friday','on 2/14','between 2027-02-14 and 2027-02-16','on 2027-02-14–16','on 2/14/2027-16'])
    assert.equal(parseCatalogueBrief(text).eventDateHint,undefined,text)
})

import {createOwnerApi,emptyOwnerInput,ownerPayload} from '../src/business/owner-catalogue.ts'
test('owner writes require explicit valid US location, supported labels and numeric values',()=>{
  const i={...emptyOwnerInput(),name:'Room',type:'Loft',address:'Test',city:'Austin',state:'TX',description:'Test',capacity:'50',price:'125.50',eventTypes:['Workshop'],amenities:['Wi-Fi']}
  assert.deepEqual(ownerPayload(i),{...i,country:'US',capacity:50,price:125.5,discount:0})
  for(const change of [{state:'ZZ'},{capacity:'-1'},{price:'1e2'},{eventTypes:[]},{amenities:['Unknown']},{discount:'101'}]) assert.throws(()=>ownerPayload({...i,...change}),AccountApiError)
})
test('owner API requires exact same HTTPS origin, checks both role responses, and drops lead identity',async()=>{
  assert.throws(()=>createOwnerApi('https://owners.example.test','https://other.example.test'),AccountApiError)
  const uid='11111111-1111-1111-1111-111111111111'
  const calls:{url:string;options:RequestInit}[]=[]
  const request=async(u:RequestInfo|URL,options?:RequestInit)=>{
    calls.push({url:String(u),options:options!})
    if(String(u).endsWith('/auth/login'))return Response.json({accessToken:'test',user:{id:uid,role:'OWNER'}})
    if(String(u).endsWith('/auth/me'))return Response.json({id:uid,role:'OWNER'})
    return Response.json([{reference:uid,venueId:uid,eventDate:'2027-01-15',guestCount:20,layout:'BANQUET',outsideCateringRequired:true,customerId:'private',email:'private'}])
  }
  const api=createOwnerApi('https://owners.example.test','https://owners.example.test',request)
  const token=await api.login('owner@example.test','test-password')
  assert.deepEqual(await api.leads(token,0),[{reference:uid,venueId:uid,eventDate:'2027-01-15',guestCount:20,layout:'BANQUET',outsideCateringRequired:true}])
  assert.equal(calls.length,3)
  for(const call of calls){assert.equal(call.options.credentials,'omit');assert.equal(call.options.redirect,'error');assert.equal(call.options.cache,'no-store')}
  const wrong=createOwnerApi('https://owners.example.test','https://owners.example.test',async()=>Response.json({accessToken:'test',user:{id:uid,role:'CUSTOMER'}}))
  await assert.rejects(()=>wrong.login('owner@example.test','test-password'),AccountApiError)
})


test('operator moderation requires exact revision, independent attestation, US approval and rejection reason',async()=>{
 const {moderationPayload,safeModerationImage}=await import('../src/business/operator-catalogue.ts')
 const s={venue:{id:operatorId,name:'Room',city:'Austin',state:'TX',country:'US',address:'Test',type:'Loft',description:'Test',capacity:20,price:100,pricing:'HOUR',discount:0,indoor:true,eventTypes:['Workshop'],amenities:[],images:[]},status:'PENDING' as const,ownerProfileId:operatorId,businessName:'Fixture',revision:'a'.repeat(64)}
 assert.equal(moderationPayload(s,true,'',true).expectedRevision,s.revision)
 assert.throws(()=>moderationPayload(s,true,'',false))
 assert.throws(()=>moderationPayload({...s,venue:{...s.venue,country:null}},true,'',true))
 assert.throws(()=>moderationPayload(s,false,'',true))
 assert.equal(moderationPayload(s,false,'Review details',true).reason,'Review details')
 assert.equal(safeModerationImage('/api/v1/images/'+operatorId+'.png'),true)
 assert.equal(safeModerationImage('https://example.test/api/v1/images/'+operatorId+'.png'),false)
})
test('operator enquiry queue strips private draft metadata and requires explicit confirmation',async()=>{
 const r={reference:operatorId,venueId:operatorId,eventDate:'2027-01-15',guestCount:20,layout:'BANQUET',outsideCateringRequired:true,status:'PENDING_REVIEW',confirmationNeeds:['food or refreshments'],draftReference:'private',email:'private'}
 const calls:string[]=[]
 const api=createOperatorApi('https://operator.example.test','https://operator.example.test',async(url,opts)=>{
  calls.push(String(url));return Response.json(opts?.method==='POST'?{...r,status:'NEEDS_CONFIRMATION'}:[r])
 })
 const [row]=await api.reviewQueue('test-token',0)
 assert.equal('draftReference' in row,false);assert.equal('email' in row,false)
 await assert.rejects(api.decide('test-token',row,'CHECKED',false))
 assert.deepEqual(row.confirmationNeeds,['food or refreshments'])
 await assert.rejects(api.decide('test-token',row,'CHECKED',true))
 await api.decide('test-token',row,'NEEDS_CONFIRMATION',true)
 assert.equal(calls.length,2)
})

test('independent parking preference cannot erase confirmed USD cap and date',async()=>{
 const {parseCatalogueBrief:p}=await import('../src/business/catalogue-brief.ts')
 const base='Board meeting in Austin, TX for 14 guests on 2027-02-14; under $2,500.'
 for(const suffix of ['', '; prefer parking.', '; parking is optional.', '; no DJ; no discount needed.']){
  const r=p(base+suffix);assert.equal(r.fields.budgetUsd,'2500.00');assert.equal(r.fields.guests,'14');assert.equal(r.eventDateHint,'2027-02-14');assert.deepEqual(r.fields.amenities,[])
 }
 for(const x of ['; budget maybe flexible', '; or $3,000', '; per person', '; plus taxes'])assert.equal(p(base+x).fields.budgetUsd,'')
})
test('negative extras do not become positive venue questions; written counts and dates are bounded',async()=>{
 const {parseCatalogueBrief:p}=await import('../src/business/catalogue-brief.ts')
 assert.deepEqual(p('No DJ; no discount needed; no meals needed').confirmationNeeds,[])
 assert.deepEqual(p('No DJ but lunch required; discount requested').confirmationNeeds,['food or refreshments','discount or promotional terms'])
 assert.equal(p('Fourteen guests on February 14, 2027').fields.guests,'14')
 assert.equal(p('Fourteen guests on February 14, 2027').eventDateHint,'2027-02-14')
 for(const x of ['one hundred and fourteen guests','between fourteen and fifteen guests','not fourteen guests','14 days','14 minutes','twenty to thirty guests'])assert.equal(p(x).fields.guests,'',x)
 assert.equal(p('twenty-five guests').fields.guests,'25')
 assert.equal(p('February 29, 2027').eventDateHint,undefined)
 assert.equal(p('February 14–15, 2027').eventDateHint,undefined)
})
test('preferably is optional and the explicit Oregon postal code is not a disjunction',async()=>{
 const {parseCatalogueBrief:p}=await import('../src/business/catalogue-brief.ts')
 assert.deepEqual(p('Workshop in Denver, CO for 20 people; preferably parking').fields.amenities,[])
 const x=p('Engagement in Portland, OR for 45 people; under $700')
 assert.equal(x.fields.event,'Engagement');assert.equal(x.fields.state,'OR');assert.equal(x.fields.budgetUsd,'700.00')
 assert.equal(p('Wedding or engagement in Portland, OR for 45 people').fields.event,'')
})

test('wide pool ranking accepts a whole vector but rejects inference count beyond budget', async () => {
  const { SemanticSession } = await import('../src/business/semantic-session.ts')
  const ports: any[] = []
  const session = new SemanticSession(()=>{
    const p={onmessage:null,onerror:null,onmessageerror:null,last:null,postMessage(data:unknown){this.last=data},terminate(){}}
    ports.push(p);return p as unknown as Worker
  })
  const inputs=Array.from({length:90},(_,i)=>({text:'space '+i}))
  assert.equal(await session.score('brief',[...inputs,{text:'extra'}]),undefined)
  assert.equal(ports.length,0)
  const accepted=session.score('brief',inputs)
  ports[0].onmessage({data:{requestId:ports[0].last.requestId,scores:Array(90).fill(.5),computedCandidates:30}})
  assert.equal((await accepted)?.scores.length,90)
  const rejected=session.score('brief',inputs)
  ports[0].onmessage({data:{requestId:ports[0].last.requestId,scores:Array(90).fill(.5),computedCandidates:31}})
  assert.equal(await rejected,undefined)
  session.dispose()
})

test('excluded or tentative days never prefill a private enquiry; independent duration preserves a USD total',async()=>{
 const {parseCatalogueBrief:p}=await import('../src/business/catalogue-brief.ts')
 const prefix='Board meeting in Austin, TX for 14 guests; '
 for(const text of ['any day except February 14, 2027','no event on February 14, 2027','February 14, 2027 is unavailable for us','February 14, 2027 is our backup only','February 14, 2027, not available','avoid 2027-02-14','2/14/2027 is tentative','cannot meet on 2027-02-14']){
  const r=p(prefix+text);assert.equal(r.eventDateHint,undefined,text);assert.ok(r.confirmationNeeds.includes('event date or date range'),text)
  assert.ok(r.notes.some(note=>note.includes('An exact event date was not selected')),text);assert.equal(r.fields.guests,'14');assert.equal(r.fields.event,'Corporate Event')
 }
 for(const text of ['on February 14, 2027; no DJ','on 2027-02-14; 2 hours','on 2/14/2027; under $2,500']){
  assert.equal(p(prefix+text).eventDateHint,'2027-02-14',text)
 }
 for(const text of ['under $2,500; 2 hours','under $2,500, 2 hours','under $2,500\n2 hours','under $2,500 in total, 2 hours including setup']){
  const r=p(prefix+text);assert.equal(r.fields.budgetUsd,'2500.00',text);assert.ok(r.confirmationNeeds.includes('event duration'),text);assert.equal(r.fields.guests,'14')
 }
 for(const text of ['under $2,500 per hour','under $2,500/hour','under $2,500; 3000','under $2,500; 2 hours per person','under $2,500; 2 hours; plus taxes','under $2,50; 2 hours','under $2,500; or $3,000']){
  assert.equal(p(prefix+text).fields.budgetUsd,'',text)
 }
})

test('ranking removes explicit contrast clauses from positive signals without changing eligibility', async () => {
  const {positiveRankingText,rankCatalogueSections,needsCatalogueConfirmation}=await import('../src/business/catalogue-rank.ts')
  assert.equal(positiveRankingText('casual team games rather than a formal meeting'),'casual team games')
  assert.equal(positiveRankingText('quiet reading, not a dance studio; whiteboards'),'quiet reading, ; whiteboards')
  assert.equal(positiveRankingText('picnic instead of indoor dining but with shade'),'picnic but with shade')
  assert.equal(positiveRankingText('no more than 40 guests, not only dinner'), 'no more than 40 guests, not only dinner')
  const candidates=Array.from({length:9},(_,i)=>({
    match:{venueId:String(i),name:'Room '+i,city:'Austin',state:'TX',generalCapacity:80,facts:null,needsConfirmation:i>=6},
    relevanceText:i===0?'formal meeting':i===1||i===8?'casual team games':'general venue'
  }))
  const rank=rankCatalogueSections('casual team games rather than a formal meeting',candidates)
  assert.equal(rank.matches[0].venueId,'1')
  assert.equal(rank.uncertain[0].venueId,'8')
  assert.equal(rank.matches.length,5)
  assert.equal(rank.uncertain.length,2)
  assert(rank.matches.every(row=>!row.needsConfirmation))
  assert(rank.uncertain.every(row=>row.needsConfirmation))
  assert.deepEqual(rankCatalogueSections('casual team games rather than a formal meeting',candidates,[1,0,0,0,0,0,0,0,NaN]),rank)
  assert.equal(rankCatalogueSections('games',candidates.slice(6)).matches.length,0)
  const budgetUnknown={...candidates[1],match:{...candidates[1].match,budgetLimitUsdCents:250000,budgetFloor:null}}
  assert(needsCatalogueConfirmation(budgetUnknown.match))
  const budgetRank=rankCatalogueSections('games',[budgetUnknown,candidates[0]])
  assert.deepEqual(budgetRank.matches,[candidates[0].match])
  assert.deepEqual(budgetRank.uncertain,[budgetUnknown.match])
})

test('categorical intent and ranking agree on explicit contrast before SQL and draft creation', async () => {
  const fs=await import('node:fs/promises')
  const {parseCatalogueBrief}=await import('../src/business/catalogue-brief.ts')
  const fixture=JSON.parse(await fs.readFile(new URL('../research/intent-evaluation/intent-contrast-regression.json',import.meta.url),'utf8'))
  const {canSuggestEvent}=await import('../src/business/intent-suggestion.ts')
  assert.equal(canSuggestEvent('family dinner rather than a wedding',''),false)
  assert.equal(canSuggestEvent('games instead of outside catering',''),false)
  for(const x of fixture.cases){
    const {fields:f,confirmationNeeds:n}=parseCatalogueBrief('Event in Austin, TX for 14 guests; '+x.tail)
    assert.deepEqual([f.event,f.outsideCateringRequired,f.layout,f.space,f.amenities,n],[x.event,x.catering,x.layout,x.space,x.amenities,x.needs],x.tail)
    assert.equal(f.city,'Austin');assert.equal(f.state,'TX');assert.equal(f.guests,'14')
  }
  for(const q of ['Games in Austin, TX rather than a group of 30 guests','Games in Austin, TX instead of 30 guests','Games in Austin, TX rather than a group of 1,000 guests']){
    assert.equal(parseCatalogueBrief(q).fields.guests,'',q)
  }
  assert.equal(parseCatalogueBrief('Games rather than in Austin, TX').fields.state,'')
  const numericContrast=parseCatalogueBrief('Event in Austin, TX for 14 guests; games rather than a 1,000 person wedding')
  assert.equal(numericContrast.fields.event,'')
  assert.deepEqual(parseCatalogueBrief('Games in Austin, TX for 14 guests; games instead of a 2.5 hour projector session').confirmationNeeds,['games or activities'])
  assert.equal(parseCatalogueBrief('Games in Austin, TX rather than a group of 1,000 guests').fields.state,'TX')
  assert.deepEqual(parseCatalogueBrief('Event in Austin, TX for 14 guests; team games rather than a formal meeting or a DJ').confirmationNeeds,['games or activities'])
  assert.equal(parseCatalogueBrief('Games in Austin, TX for 14 guests; instead of under $2,500').fields.budgetUsd,'')
  const independent=parseCatalogueBrief('Event in Austin, TX for 14 guests on 2027-02-14; under $2,500; games instead of a projector')
  assert.equal(independent.fields.budgetUsd,'2500.00')
  assert.equal(independent.eventDateHint,'2027-02-14')
  assert.deepEqual(independent.confirmationNeeds,['games or activities','event date or date range'])
})
