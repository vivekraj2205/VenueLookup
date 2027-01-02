import { catalogueEvents, CATALOGUE_BRIEF_LIMIT } from './catalogue-brief.ts'
import prototypes from './event-prototypes.json' with { type: 'json' }
import { splitExplicitContrast } from './contrast.ts'
import type { SemanticSession } from './semantic-session.ts'

// These thresholds were fixed on the small development set, not its held-out prompts.
// The score is embedding similarity, NOT a calibrated confidence or evidence of venue fit.
export const EVENT_SIMILARITY_THRESHOLD = 0.30
export const EVENT_MARGIN_THRESHOLD = 0.06

export function canSuggestEvent(description: string, event: string): boolean {
  return !event && !!description.trim() && description.length <= CATALOGUE_BRIEF_LIMIT &&
    splitExplicitContrast(description).rejected.length === 0 &&
    !/\b(?:no|not|without|optional|either|or|prefer(?:red)?|maybe|unless|except|undecided)\b|\b(?:nice to have|if possible|would be nice|nothing else decided)\b|don['’]t/i.test(description)
}

export function eventFromScores(scores: number[]): string | undefined {
  if (scores.length !== prototypes.length || !scores.every(x => Number.isFinite(x) && x >= -1 && x <= 1)) return undefined
  const bestByLabel = new Map<string, number>()
  prototypes.forEach((p,i) => {
    if (catalogueEvents.some(label => label === p.label)) bestByLabel.set(p.label, Math.max(bestByLabel.get(p.label) ?? -1, scores[i]))
  })
  const best = [...bestByLabel].sort((a,b)=>b[1]-a[1])
  return best.length >= 2 && best[0][1] >= EVENT_SIMILARITY_THRESHOLD &&
    best[0][1]-best[1][1] >= EVENT_MARGIN_THRESHOLD ? best[0][0] : undefined
}

export async function suggestEvent(session: SemanticSession, description: string) {
  if (!canSuggestEvent(description,'')) return undefined
  const result = await session.score(description, prototypes.map(p => ({text:p.text, embedding:p.embedding})))
  return result ? eventFromScores(result.scores) : undefined
}
