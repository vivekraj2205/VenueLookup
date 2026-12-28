// Opt-in hosted build only. A dedicated, disposable worker keeps inference off the UI thread.
// No descriptions, embeddings, or scores are sent to server or stored in browser storage.
export const localSemanticEnabled = import.meta.env.VITE_LOCAL_SEMANTIC === '1'
export function localSemanticScores(query: string, texts: string[]): Promise<number[] | undefined> {
  if (!localSemanticEnabled || !texts.length || texts.length > 30 || !query.trim()) return Promise.resolve(undefined)
  return new Promise(resolve => {
    let worker: Worker
    try {
      worker = new Worker(new URL('/semantic-v1/semantic-worker.mjs', window.location.origin), {type:'module'})
    } catch {
      resolve(undefined)
      return
    }
    const finish = (scores?: number[]) => {
      clearTimeout(timer)
      worker.terminate()
      resolve(scores)
    }
    const timer = setTimeout(() => finish(), 45_000)
    worker.onerror = () => finish()
    worker.onmessageerror = () => finish()
    worker.onmessage = ({data}) => {
      const scores = data?.scores
      finish(Array.isArray(scores) && scores.length === texts.length &&
        scores.every(item => typeof item === 'number' && Number.isFinite(item) && item >= -1 && item <= 1) ? scores : undefined)
    }
    try { worker.postMessage({query,texts}) }
    catch { finish() }
  })
}
