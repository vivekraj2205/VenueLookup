export type PilotRequirements = { seated: boolean; outsideCatering: boolean }
type PilotFacts = {
  source: 'Demo fixture'
  lastVerifiedOn: null
  seatedCapacity: number | null
  outsideCatering: 'allowed' | 'not allowed' | null
}

const fixtures: Record<string, PilotFacts> = {
  v1: { source: 'Demo fixture', lastVerifiedOn: null, seatedCapacity: 60, outsideCatering: 'not allowed' },
  v2: { source: 'Demo fixture', lastVerifiedOn: null, seatedCapacity: 100, outsideCatering: 'allowed' },
}

export function detectPilotRequirements(text: string): PilotRequirements {
  const positive = (pattern: RegExp) => {
    const match = pattern.exec(text)
    return Boolean(match && !/\b(?:no|without|not|don't need|do not need)\s+(?:[\w-]+\s+){0,2}$/i.test(text.slice(0, match.index))
      && !/^\s+(?:optional|not required)\b/i.test(text.slice(match.index + match[0].length)))
  }
  return {
    seated: positive(/\b(?:seated|banquet)\b/i),
    outsideCatering: positive(/\b(?:outside|external|own) cater(?:ing|ers?)\b/i),
  }
}

export function assessVenueFacts(id: string, guests: string, requirements: PilotRequirements) {
  const facts = Object.hasOwn(fixtures, id) ? fixtures[id] : undefined
  const seated = facts?.seatedCapacity ?? null
  const catering = facts?.outsideCatering ?? null
  const excludes = (requirements.seated && seated !== null && Number(guests) > seated)
    || (requirements.outsideCatering && catering === 'not allowed')
  const provisional = (requirements.seated && (seated === null || Number(guests) <= 0))
    || (requirements.outsideCatering && catering === null)
  return {
    excludes, provisional,
    seated: seated === null ? 'Seated capacity unknown' : `Seats ${seated} in the demo layout`,
    catering: catering === null ? 'Outside catering policy unknown' : `Outside catering ${catering} in demo data`,
    source: facts?.source ?? 'No layout or policy details on file',
    verification: facts?.lastVerifiedOn ?? 'No real-world verification date',
  }
}
