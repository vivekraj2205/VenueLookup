// Opt-in hosted build only. A dedicated, disposable worker keeps inference off the UI thread.
// No descriptions, embeddings, or scores are sent to server or stored in browser storage.
import type { CatalogueCandidate } from './account-enquiry.ts'

export const localSemanticEnabled = import.meta.env.VITE_LOCAL_SEMANTIC === '1'
export type LocalSemanticResult = { scores: number[]; computedCandidates: number }
export function localSemanticScores(query: string, candidates: CatalogueCandidate[]): Promise<LocalSemanticResult | undefined> {
  if (!localSemanticEnabled || !candidates.length || candidates.length > 30 || !query.trim()) return Promise.resolve(undefined)
  return new Promise(resolve => {
    let worker: Worker
    try {
      worker = new Worker(new URL('/semantic-v1/semantic-worker-v2.mjs', window.location.origin), {type:'module'})
    } catch {
      resolve(undefined)
      return
    }
    const finish = (result?: LocalSemanticResult) => {
      clearTimeout(timer)
      worker.terminate()
      resolve(result)
    }
    const timer = setTimeout(() => finish(), 45_000)
    worker.onerror = () => finish()
    worker.onmessageerror = () => finish()
    worker.onmessage = ({data}) => {
      const scores = data?.scores
      finish(Array.isArray(scores) && scores.length === candidates.length &&
        scores.every(item => typeof item === 'number' && Number.isFinite(item) && item >= -1 && item <= 1) &&
        Number.isSafeInteger(data.computedCandidates) && data.computedCandidates >= 0 &&
        data.computedCandidates <= candidates.length ? { scores, computedCandidates: data.computedCandidates } : undefined)
    }
    try { worker.postMessage({query,candidates:candidates.map(c => ({ text:c.relevanceText, embedding:c.embedding }))}) }
    catch { finish() }
  })
}
