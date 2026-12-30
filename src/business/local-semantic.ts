// Opt-in hosted build only. A bounded worker holds only static model/session state.
import type { CatalogueCandidate } from './account-enquiry.ts'
import { SemanticSession } from './semantic-session.ts'

export const localSemanticEnabled = import.meta.env.VITE_LOCAL_SEMANTIC === '1'
export function createLocalSemanticSession() {
  return new SemanticSession(() => new Worker(new URL('/semantic-v1/semantic-worker-v4.mjs', window.location.origin), {type:'module'}))
}
export function localSemanticScores(session: SemanticSession, query: string, candidates: CatalogueCandidate[]) {
  if (!localSemanticEnabled || document.visibilityState === 'hidden') return Promise.resolve(undefined)
  return session.score(query, candidates.map(c => ({ text:c.relevanceText, embedding:c.embedding })))
}
