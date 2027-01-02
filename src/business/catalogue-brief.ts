import { splitExplicitContrast } from './contrast.ts'
import type { EnquiryLayout } from './account-enquiry.ts'
import { explicitState, usdCents, dollarsInput, type UsState } from './us-market.ts'

// These are the public API's supported listing values, not sample venue data.
const events = [
  ['Birthday', /\bbirthday\b/i],
  ['Wedding', /\bwedding\b/i],
  ['Baby Shower', /\bbaby shower\b/i],
  ['Corporate Event', /\b(?:corporate event|corporate gathering|conference|business meeting|product launch(?:ing)?|launch event|investor(?:s[’']?)? meeting|board meeting|(?:team|office|corporate) offsite)\b/i],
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
  state: UsState | ''
  guests: string
  budgetUsd: string
  layout: EnquiryLayout
  outsideCateringRequired: boolean
  event: string
  space: '' | 'indoor' | 'outdoor'
  amenities: string[]
}

export const emptyCatalogueBrief = (): CatalogueBriefFields => ({
  city: '', state: '', guests: '', budgetUsd: '', layout: 'UNSPECIFIED', outsideCateringRequired: false,
  event: '', space: '', amenities: [],
})

/**
 * Conservative, offline extraction. No raw text leaves the browser or gets
 * persisted. The caller must display the extracted fields for review; it
 * must not fetch or save on parse alone.
 */
export function parseCatalogueBrief(raw: string): { fields: CatalogueBriefFields; notes: string[]; confirmationNeeds: string[]; eventDateHint?: string } {
  const fields = emptyCatalogueBrief()
  const notes: string[] = []
  if (raw.length > CATALOGUE_BRIEF_LIMIT) {
    return { fields, notes: ['The description is too long. Shorten it or enter the filters manually.'], confirmationNeeds: [] }
  }
  const text = raw.trim()
  const contrast = splitExplicitContrast(text)
  // An explicit state is needed before a US search. Treat state names alone as
  // state-wide, and do not infer state from city or silently resolve ambiguity.
  const locations = [...text.matchAll(/\bin\s+([\p{L}\p{M}][\p{L}\p{M} .’'-]{0,99}?)(?=\s+(?:for|with|on|under|below|near|within|budget|seating|around|at|having|next|tomorrow|this|rather than|instead of|but)\b|[,;.!?\n]|$)/giu)]
  const location = locations.length === 1 && !contrast.rejected.some(clause => /\bin\s+[\p{L}]/iu.test(clause)) ? locations[0] : undefined
  const phrase = location?.[1].trim() ?? ''
  if (phrase && !/\b(?:or|and|between)\b/i.test(phrase)) {
    const state = explicitState(phrase)
    const following = text.slice((location?.index??0)+(location?.[0].length??0))
    const commaState = /^,\s*([A-Za-z ]{2,25}?)(?=\s+(?:for|with|on|under|below|near|within|budget|seating|around|at|having|next|tomorrow|this|rather than|instead of|but)\b|[,;.!?\n]|$)/.exec(following)
    const stateAfter = commaState ? explicitState(commaState[1]) : ''
    const suffix = /^(.*?)\s+([A-Z]{2})$/.exec(phrase)
    const stateSuffix = suffix ? explicitState(suffix[2]) : ''
    if(stateAfter) { fields.city=phrase; fields.state=stateAfter }
    else if(state) fields.state=state
    else if(stateSuffix) { fields.city=suffix![1]; fields.state=stateSuffix }
    else fields.city=phrase
  }
  if (!fields.state) notes.push('Select a US state to search. We will not guess a state from a city name.')
  if (fields.state && !fields.city) notes.push('Searching the whole state; enter a city to narrow the results.')
  if (/\bnear\b/i.test(text)) notes.push('Distance and nearby-location requirements need confirmation.')

  // Numeric and bounded written headcounts. Refuse partial matches from
  // hundreds, ranges, alternatives, decimals or explicitly negated counts.
  const ones = ['one','two','three','four','five','six','seven','eight','nine']
  const teens = ['ten','eleven','twelve','thirteen','fourteen','fifteen','sixteen','seventeen','eighteen','nineteen']
  const tens = ['twenty','thirty','forty','fifty','sixty','seventy','eighty','ninety']
  const words = [...ones,...teens,...tens].join('|')
  const written = '(?:'+tens.join('|')+')(?:[- ](?:'+ones.join('|')+'))?|(?:'+[...ones,...teens].join('|')+')'
  const unitPattern = 'guests?|people|attendees|persons?|members?|participants?|pax|adults?|colleagues?|employees?|staff members?|friends and family'
  const countPattern = new RegExp('\\b(\\d+(?:,\\d{3})*|'+written+')\\s*(?:'+unitPattern+')\\b','gi')
  const counts = [...text.matchAll(countPattern)]
  if(counts.length===1 && !contrast.rejected.some(clause=>{countPattern.lastIndex=0;return countPattern.test(clause)})){
    const m=counts[0], before=text.slice(0,m.index), after=text.slice(m.index+m[0].length)
    const count=m[1].toLowerCase(), parts=count.split(/[- ]/), digit=/^\d/.test(count)
    const n=digit?Number(count.replaceAll(',','')):ones.includes(parts[0])?ones.indexOf(parts[0])+1:teens.includes(parts[0])?teens.indexOf(parts[0])+10:(tens.indexOf(parts[0])+2)*10+(parts.length===2?ones.indexOf(parts[1])+1:0)
    const earlier=new RegExp('(?:\\d[\\d,]*|\\b(?:'+words+'|hundred|thousand|million))\\s*(?:[-–—]|to|or|and)?\\s*$','i')
    const uncertainCount=/\b(?:no|not|without|except|rather than|instead of|less than|more than|up to|between|either|at least|at most)\s*$/i
    if(Number.isSafeInteger(n)&&n>=1&&n<=10000&&!/[\d.,-]$/.test(before)&&!earlier.test(before)&&!uncertainCount.test(before)&&!/^\s*(?:or|to|[-–—])\s*\d/i.test(after))fields.guests=String(n)
  }
  if(!fields.guests)notes.push('Enter one guest count between 1 and 10,000.')

  // Do not discard established requirements because an independently scoped
  // clause contains an optional or negative requirement. Lists with unclear
  // scope remain conservative; a conflicting mention always wins over a match.
  const rawClauses = text.split(/[;\n]+|\.(?=\s+[A-Z])|(?<=\brequired)\s+and\s+|(?<=\bmandatory)\s+and\s+|,\s*(?=(?:no|without|not|prefer|maybe)\b)/i)
  // Use exactly the same scoped contrast as ranking, before selecting hard
  // categorical filters or carrying unverified needs into drafts. Do NOT
  // sanitize numeric, date or monetary input: their own polarity rules apply.
  const clauses = contrast.rejected.length ? contrast.positive.split(/[;\n]+|\.(?=\s+[A-Z])|\bbut\b|(?<=\brequired)\s+and\s+|(?<=\bmandatory)\s+and\s+|,\s*(?=(?:no|without|not|prefer|maybe)\b)/i) : rawClauses
  if (contrast.rejected.length) notes.push('Explicitly contrasted ideas are not selected as positive filters. Review any remaining preferences.')
  const uncertain = /\b(?:no|not|without|optional|either|or|prefer(?:red|ably)?|maybe|unless|except)\b|\bnice to have\b|\bif possible\b|\bwould be nice\b|don['’]t/i
  // Oregon's explicit USPS code is not an alternative conjunction.
  const uncertaintyText=(clause:string)=>fields.state==='OR'&&fields.city?clause.replace(/,\s*OR(?=\s|[,;.!?]|$)/g,', Oregon'):clause
  const definite = clauses.filter(clause => !uncertain.test(uncertaintyText(clause)))
  const ambiguous = clauses.filter(clause => uncertain.test(uncertaintyText(clause)))
  const allMatches = (pattern: RegExp) => clauses.some(clause => pattern.test(clause))
  const confirmed = (pattern: RegExp) => definite.some(clause => pattern.test(clause)) && !ambiguous.some(clause => pattern.test(clause)) && !contrast.rejected.some(clause => pattern.test(clause))
  if (ambiguous.length) notes.push('Exclusions, alternatives or optional preferences need review. Only independently clear requirements are selected.')
  const eventMatches = events.filter(([, pattern]) => allMatches(pattern))
  if (eventMatches.length === 1 && confirmed(eventMatches[0][1])) fields.event = eventMatches[0][0]
  else if (eventMatches.length > 1) notes.push('More than one event type was mentioned. Choose the required event type.')
  const seated = /\b(?:banquet(?: tables| seating)?|seated dinner|seated banquet|dinner seating)\b/i
  const standing = /\b(?:standing(?: reception| event)?|cocktail reception)\b/i
  const otherLayout = /\b(?:theat(?:er|re)|classroom|boardroom|seated reception|seated guests)\b/i
  if (confirmed(seated) && !allMatches(standing) && !allMatches(otherLayout)) fields.layout = 'BANQUET'
  if (confirmed(standing) && !allMatches(seated) && !allMatches(otherLayout)) fields.layout = 'STANDING'
  if ((allMatches(seated) && allMatches(standing)) || allMatches(otherLayout)) notes.push('Layout needs clarification. The catalogue supports banquet tables or standing.')
  fields.outsideCateringRequired = confirmed(/\b(?:outside|external|own) cater(?:ing|ers?)\b/i)
  const indoor = /\bindoor(?:s)?\b/i
  const outdoor = /\boutdoor(?:s)?\b(?!\s+space)/i
  if (confirmed(indoor) && !allMatches(outdoor)) fields.space = 'indoor'
  if (confirmed(outdoor) && !allMatches(indoor)) fields.space = 'outdoor'
  if (allMatches(indoor) && allMatches(outdoor)) notes.push('Both indoor and outdoor were mentioned. Choose a setting if required.')
  fields.amenities = amenities.filter(([, pattern]) => confirmed(pattern)).map(([label]) => label)
  if (/\b(?:next|this)\s+(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b|\btomorrow\b|\b\d{4}-\d{2}-\d{2}\b/i.test(text)) notes.push('Event date needs confirmation; this search does not establish availability.')
  // Extra requirements are never silently dropped or treated as verified.
  const extras = [
    ['food or refreshments', /\b(?:snacks?|refreshments?|lunch|dinner|breakfast|meals?|food|in-house catering)\b/i],
    ['DJ or live music', /\b(?:djs?|live music|entertainment)\b/i],
    ['games or activities', /\b(?:games?|activities|team building)\b/i],
    ['event date or date range', /\b(?:next|this)\s+(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b|\btomorrow\b|\b\d{4}-\d{2}-\d{2}\b|\b(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\s+\d{1,2}\b|\b\d{1,2}\/\d{1,2}(?:\/\d{2,4})?\b/i],
    ['event duration', /\b\d+(?:[.,]\d+)?\s*(?:minutes?|hours?|days?|weeks?)\b|\b(?:half|full)[ -]day\b/i],
    ['decor or venue style', /\b(?:decor(?:ation|ations)?|design|style|theme|rustic|modern|elegant|vintage|luxury)\b/i],
    ['discount or promotional terms', /\b(?:discounts?|promotions?|deals?|offers?|coupon|special rate)\b/i],
    ['A/V equipment or projector', /\b(?:a\/v|av equipment|audio[ -]visual|projectors?|presentation screens?)\b/i],
  ] as const
  // Positive or optional unverified needs only. An explicit negation
  // must not become a positive "ask the venue" prompt. Mixed lists with
  // unclear scope abstain, separate clauses preserve independent needs.
  const extraClauses = clauses.flatMap(c=>c.split(/\bbut\b|\band\s+(?=(?:no|not|without)\b)/i))
  const negativeExtra = /\b(?:no|not|without|exclude|excluded|unneeded|unnecessary|skip|never|neither)\b|don['’]t|doesn['’]t/i
  const mentioned = extras.filter(([,pattern])=>extraClauses.some(c=>pattern.test(c)&&!negativeExtra.test(c))).map(([name])=>name)
  // US launch currency is explicit. Never convert foreign currencies or partial
  // prices; do not treat hourly/per-person rates or ranges as total budgets.
  const budgetMention = /[$₹€£]|\b(?:budget|price|cost|under|below|INR|USD|EUR|GBP|CAD|AUD|rupees?|dollars?)\b|\b\d+(?:[.,]\d+)*\s*(?:k|lakhs?|lacs?|crores?)\b/i
  if (budgetMention.test(text)) {
    const money = /(?:US\$|\$|\bUSD\b)\s*([0-9][0-9,]*(?:\.\d+)?)(?:\s*(k)\b)?|\b([0-9][0-9,]*(?:\.\d+)?)(?:\s*(k)\b)?\s*(?:USD|US dollars?)\b/gi
    const matches = [...text.matchAll(money)]
    // Keep independent preferences out of budget ambiguity. Foreign
    // currencies, multiple amounts, unit prices and conditional total
    // qualifications remain unsafe, even if stated in another clause.
    const globalUnsafe=/[₹€£]|\b(?:INR|EUR|GBP|CAD|AUD|NZD|MXN|rupees?|per|hourly|daily|each|plus|taxes|excluding)\b|\b(?:CA|AU|NZ|S)\$/i
    const budgetAmbiguous=contrast.rejected.some(c=>budgetMention.test(c)) || rawClauses.some(c=>budgetMention.test(c)&&/\b(?:or|between|prefer(?:red|ably)?|maybe|not|no|without|optional|either)\b/i.test(uncertaintyText(c)))
    if(matches.length===1&&!globalUnsafe.test(text)&&!budgetAmbiguous){
      const m=matches[0], before=text.slice(0,m.index).trimEnd()
      const amountToken=m[1]??m[3]
      const amount=amountToken.replace(/,$/,'')
      const after=(amountToken.endsWith(',')?',':'')+text.slice(m.index+m[0].length)
      const unit=(m[2]??m[4]??'').toLowerCase()
      let cents=usdCents(amount)
      if(cents!==null&&unit==='k')cents=usdCents(String(cents*10))
      if(cents!==null && /\b(?:under|below|within|up to|budget(?: of)?)\s*:?$/i.test(before) &&
          /^(?:\s*(?:$|[,;.!?](?!\s*\d)|(?:[,;]|\r?\n)\s*\d+(?:[.,]\d+)?\s*(?:minutes?|hours?|days?|weeks?)\b|(?:with|for|on|in|including|total|max|maximum)\b))/i.test(after))fields.budgetUsd=dollarsInput(cents)
    }
    if(fields.budgetUsd)notes.push('Review the maximum USD budget. Only venues with a current independently reviewed minimum above it are excluded; final total remains unknown.')
    else notes.push('Budget is not filtered from this text. Enter one maximum total in USD if intended; no currency conversion or estimated price is used.')
  }
  // A single explicitly dated calendar day can prefill the draft for review.
  // Never use it as a venue-availability filter or resolve relative dates/ranges.
  const datePattern = /\b(\d{4})-(\d{2})-(\d{2})\b|\b(\d{1,2})\/(\d{1,2})\/(\d{4})\b|\b(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\s+(\d{1,2}),?\s+(\d{4})\b/gi
  const dates=[...text.matchAll(datePattern)]
  // Dates require their own polarity check. Keep commas and conjunctions
  // inside a sentence so e.g. "February 14, 2027, not available" is not
  // split into an apparently positive date. Independent semicolon/newline
  // clauses (e.g. no DJ) do not cancel an otherwise explicit date.
  const dateClauses=text.split(/[;\n]+|\.(?=\s+[A-Z])/)
  const dateAmbiguous=dateClauses.some(c=>{
    datePattern.lastIndex=0
    return datePattern.test(c)&&/\b(?:or|between|through|until|from|maybe|not|no|before|after|within|except|excluding|exclude[ds]?|avoid(?:ing)?|unavailable|backup|alternative|tentative|optional|prefer(?:red|ably)?|unless|rather than|instead of|unconfirmed)\b|can['’]t|cannot|won['’]t|doesn['’]t/i.test(uncertaintyText(c))
  })
  let eventDateHint: string | undefined
  if(dates.length===1 && !/\b\d{4}-\d{2}-\d{2}\s*[-–—]\s*\d|\b\d{1,2}\/\d{1,2}\/\d{4}\s*[-–—]\s*\d/i.test(text) && !dateAmbiguous && !/\b(?:next|tomorrow)\b|\d\s*[-–—]\s*\d{1,2}\/\d{1,2}/i.test(text)){
    const m=dates[0], year=Number(m[1]??m[6]??m[9]), month=m[7]?['jan','feb','mar','apr','may','jun','jul','aug','sep','oct','nov','dec'].indexOf(m[7].slice(0,3).toLowerCase())+1:Number(m[2]??m[4]), day=Number(m[3]??m[5]??m[8])
    const d=new Date(Date.UTC(year,month-1,day))
    if(year>=2000&&year<=2100&&d.getUTCFullYear()===year&&d.getUTCMonth()===month-1&&d.getUTCDate()===day)eventDateHint=d.toISOString().slice(0,10)
  }
  if(eventDateHint)notes.push('Review event date '+eventDateHint+'; availability is not checked.')
  else if(dates.length){
    notes.push('An exact event date was not selected. Choose the intended date yourself; availability is not checked.')
    // A denied, tentative or invalid day is not a positive date request,
    // but it does need neutral clarification before sharing a draft.
    if(!mentioned.includes('event date or date range')) {
      mentioned.push('event date or date range')
      mentioned.sort((a,b)=>extras.findIndex(([name])=>name===a)-extras.findIndex(([name])=>name===b))
    }
  }
  if(mentioned.length) notes.push('Confirm separately (not verified search filters): '+mentioned.join(', ')+'.')
  return { fields, notes, confirmationNeeds: mentioned, eventDateHint }
}
