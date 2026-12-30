import { CATALOGUE_CANDIDATE_LIMIT } from './account-enquiry.ts'

// One bounded, in-memory worker per mounted search panel. No storage or query cache.
export type SemanticInput = { text: string; embedding?: unknown | null }
export type LocalSemanticResult = { scores: number[]; computedCandidates: number }
type WorkerPort = Pick<Worker, 'onmessage' | 'onerror' | 'onmessageerror' | 'postMessage' | 'terminate'>
const defaults = { timeoutMs: 45_000, idleMs: 60_000, maxAgeMs: 300_000, maxRuns: 8 }

export class SemanticSession {
  private worker?: WorkerPort
  private pending?: (result?: LocalSemanticResult) => void
  private timer?: ReturnType<typeof setTimeout>
  private idle?: ReturnType<typeof setTimeout>
  private age?: ReturnType<typeof setTimeout>
  private runs = 0
  private sequence = 0
  private readonly createWorker: () => WorkerPort
  private readonly limits: typeof defaults
  constructor(createWorker: () => WorkerPort, limits = defaults) {
    this.createWorker = createWorker
    this.limits = limits
  }

  dispose() {
    clearTimeout(this.timer)
    clearTimeout(this.idle)
    clearTimeout(this.age)
    const worker = this.worker
    this.worker = undefined
    if (worker) {
      worker.onmessage = worker.onerror = worker.onmessageerror = null
      worker.terminate()
    }
    const finish = this.pending
    this.pending = undefined
    finish?.()
    this.runs = 0
  }

  score(query: string, candidates: SemanticInput[]): Promise<LocalSemanticResult | undefined> {
    if (!query.trim() || query.length > 600 || !candidates.length || candidates.length > CATALOGUE_CANDIDATE_LIMIT) return Promise.resolve(undefined)
    // At most one request in flight. Superseding a request kills its worker.
    if (this.pending || this.runs >= this.limits.maxRuns) this.dispose()
    clearTimeout(this.idle)
    if (!this.worker) {
      try { this.worker = this.createWorker() } catch { return Promise.resolve(undefined) }
      this.age = setTimeout(() => this.dispose(), this.limits.maxAgeMs)
    }
    const worker = this.worker
    const requestId = ++this.sequence
    const count = candidates.length
    this.runs++
    return new Promise(resolve => {
      this.pending = resolve
      const fail = () => { if (this.worker === worker) this.dispose() }
      this.timer = setTimeout(fail, this.limits.timeoutMs)
      worker.onerror = fail
      worker.onmessageerror = fail
      worker.onmessage = ({ data }) => {
        if (this.worker !== worker || !this.pending || data?.requestId !== requestId) return
        const scores = data?.scores
        if (!Array.isArray(scores) || scores.length !== count ||
            !scores.every(item => typeof item === 'number' && Number.isFinite(item) && item >= -1 && item <= 1) ||
            !Number.isSafeInteger(data.computedCandidates) || data.computedCandidates < 0 || data.computedCandidates > Math.min(count, 30)) {
          fail()
          return
        }
        clearTimeout(this.timer)
        this.pending = undefined
        worker.onmessage = null
        resolve({ scores, computedCandidates: data.computedCandidates })
        if (this.runs >= this.limits.maxRuns) this.dispose()
        else this.idle = setTimeout(() => this.dispose(), this.limits.idleMs)
      }
      try { worker.postMessage({ requestId, query, candidates }) } catch { fail() }
    })
  }
}
