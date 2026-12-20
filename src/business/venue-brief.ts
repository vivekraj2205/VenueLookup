import { amenities, categories } from '../data.ts'

export type VenueBrief = {
  city: string
  event: string
  guests: string
  budget: string
  space: '' | 'indoor' | 'outdoor'
  required: string[]
  unverified: string[]
}

const aliases: Record<string, RegExp> = {
  Parking: /\bparking\b/i,
  Kitchen: /\bkitchen\b/i,
  'Wi-Fi': /\bwi[ -]?fi\b/i,
  Pool: /\bpool\b/i,
  'Wheelchair access': /\b(?:wheelchair(?: access(?:ible)?)?|accessible)\b/i,
  'Outdoor space': /\boutdoor space\b/i,
  'Air conditioning': /\b(?:air conditioning|a\/c)\b/i,
  'Tables & chairs': /\b(?:tables (?:and|&) chairs|chairs (?:and|&) tables)\b/i,
  'Sound system': /\bsound system\b/i,
  'Pet friendly': /\bpet[ -]friendly\b/i,
  'Near airport': /\bnear (?:the )?airport\b/i,
}
const cities = ['Austin', 'Dallas', 'Houston', 'San Antonio', 'Dripping Springs', 'Fredericksburg']
const rules: [RegExp, string][] = [
  [/\b(?:outside|external|own|bring (?:our|your) own) cater(?:ing|ers?)\b/i, 'Outside catering policy'],
  [/\b(?:seated|banquet|theater|theatre|classroom|boardroom)\b/i, 'Capacity for your requested layout'],
  [/\b(?:alcohol|bar service|byob)\b/i, 'Alcohol and bar policy'],
  [/\b(?:curfew|noise|amplified)\b/i, 'Noise limits and cutoff time'],
  [/\b(?:vegan|halal|kosher|gluten[- ]free)\b/i, 'Dietary accommodations'],
]
const negated = (prefix: string) => /\b(?:no|not|without|do not need|don't need)\s+(?:[\w-]+\s+){0,2}$/i.test(prefix)

export function parseVenueBrief(text: string): VenueBrief {
  const unverified = rules.filter(([pattern]) => pattern.test(text)).map(([, label]) => label)
  const occurrence = (pattern: RegExp) => {
    const match = pattern.exec(text)
    if (!match) return false
    if (!negated(text.slice(0, match.index)) && !/^\s*(?:not required|optional)\b/i.test(text.slice(match.index + match[0].length))) return true
    unverified.push('Exclusions or optional features')
    return false
  }
  const indoor = occurrence(/\bindoor(?:s)?\b/i)
  const outdoor = occurrence(/\boutdoor(?:s)?\b/i)
  if (indoor && outdoor) unverified.push('Preferred indoor or outdoor setting')
  const guest = /\b([0-9]+(?:,[0-9]{3})*)\s*(?:guests?|people|attendees|persons?)\b/i.exec(text)
  const budget = /\b(?:under|below|less than|max(?:imum)?(?: of)?|budget(?: of)?|up to)\s*\$?\s*(\d+(?:,\d{3})*(?:\.\d+)?)(?:\s*(k))?(?!\w|[.,]\d)/i.exec(text)
  const budgetNumber = budget ? Number(budget[1].replaceAll(',', '')) * (budget[2] ? 1000 : 1) : 0
  const unsupportedCurrency = /(?:₹|€|£|\b(?:INR|EUR|GBP|CAD|AUD)\b)/i.test(text)
  if (unsupportedCurrency) unverified.push('Budget in a currency other than USD')
  const city = cities.find((name) => new RegExp('\\b' + name + '\\b', 'i').test(text)) ?? ''
  if (!city && /\b(?:[Ii]n|[Nn]ear)\s+[A-Z][a-z]/.test(text)) unverified.push('Location not detected in the demo catalog')
  return {
    city,
    event: categories.find(({ name }) => new RegExp('\\b' + name + '\\b', 'i').test(text))?.name
      ?? (/\b(?:team|office|corporate) offsite\b/i.test(text) ? 'Corporate Event' : ''),
    guests: guest && Number(guest[1].replaceAll(',', '')) > 0 ? guest[1].replaceAll(',', '') : '',
    budget: budgetNumber > 0 && !unsupportedCurrency ? String(budgetNumber) : '',
    space: indoor === outdoor ? '' : indoor ? 'indoor' : 'outdoor',
    required: amenities.filter((item) => occurrence(aliases[item])),
    unverified: [...new Set(unverified)],
  }
}

export const SHORTLIST_LIMIT = 5
