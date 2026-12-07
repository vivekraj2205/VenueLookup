import { categories, type Booking, type BookingStatus, type Role, type Venue } from '../data.ts'
import { isValidLocalDate } from './local-date.ts'

export const DEMO_CUSTOMER_EMAIL = 'alex@demo.com'
export const DEMO_OWNER_ID = 'owner-1'

export type BookingRequestInput = {
  date: string
  start: string
  end: string
  guests: number
  event: string
}

export type VenueListingInput = {
  name: string
  type: string
  city: string
  state: string
  address: string
  price: number
  capacity: number
  description: string
}

export function validateBookingRequest(
  venue: Venue,
  input: BookingRequestInput,
  today: string,
): string | null {
  if (venue.status !== 'APPROVED') return 'This venue is not currently bookable'
  if (!isValidLocalDate(input.date) || input.date < today) return 'Choose a valid date that is today or later'
  if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(input.start) || !/^([01]\d|2[0-3]):[0-5]\d$/.test(input.end)) {
    return 'Enter valid start and end times'
  }
  if (input.end <= input.start) return 'End time must be after start time'
  if (!Number.isInteger(input.guests) || input.guests < 1 || input.guests > venue.capacity) {
    return `Guest count must be between 1 and ${venue.capacity}`
  }
  if (!categories.some((category) => category.name === input.event)) return 'Choose a supported event type'
  return null
}

export function validateVenueListing(input: VenueListingInput): string | null {
  const requiredText = [input.name, input.type, input.city, input.state, input.address, input.description]
  if (requiredText.some((value) => typeof value !== 'string' || value.trim() === '')) {
    return 'Complete all venue listing fields'
  }
  if (!/^[a-z]{2}$/i.test(input.state.trim())) return 'Enter a two-letter state code'
  if (!Number.isFinite(input.price) || input.price <= 0) return 'Enter a valid positive hourly price'
  if (!Number.isInteger(input.capacity) || input.capacity < 1) return 'Guest capacity must be a positive whole number'
  return null
}

export function canManageDemoBooking(booking: Booking, role: Role): boolean {
  if (role === 'ADMIN') return true
  if (role === 'OWNER') return booking.ownerId === DEMO_OWNER_ID
  return booking.customerEmail === DEMO_CUSTOMER_EMAIL
}

export function canCreateDemoBooking(role: Role): boolean {
  return role === 'CUSTOMER'
}

export function canTransitionBooking(
  booking: Booking,
  nextStatus: BookingStatus,
  role: Role,
): boolean {
  if (!canManageDemoBooking(booking, role)) return false
  if (role === 'OWNER') {
    return booking.status === 'PENDING' && (nextStatus === 'ACCEPTED' || nextStatus === 'REJECTED')
  }
  if (role === 'CUSTOMER') {
    return booking.status === 'PENDING' && nextStatus === 'CANCELLED'
  }
  if (role === 'ADMIN') {
    return (booking.status === 'PENDING' && (nextStatus === 'ACCEPTED' || nextStatus === 'REJECTED' || nextStatus === 'CANCELLED')) ||
      (booking.status === 'ACCEPTED' && (nextStatus === 'CANCELLED' || nextStatus === 'COMPLETED'))
  }
  return false
}

export function canSimulatePayment(booking: Booking, role: Role): boolean {
  return role === 'CUSTOMER' &&
    canManageDemoBooking(booking, role) &&
    booking.status === 'ACCEPTED' &&
    booking.payment !== 'SUCCEEDED'
}

export function canModerateDemoListing(venue: Venue, nextStatus: Venue['status'], role: Role): boolean {
  return role === 'ADMIN' &&
    venue.status === 'PENDING' &&
    (nextStatus === 'APPROVED' || nextStatus === 'REJECTED')
}
