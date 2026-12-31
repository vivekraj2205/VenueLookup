// Dedicated worker. Only self-hosted static assets are consulted. No telemetry or query network requests.
import * as ort from './ort.wasm.min.mjs'
import { Tokenizer } from './tokenizers.min.mjs'

const local = name => new URL(name, import.meta.url).href
ort.env.wasm.numThreads = 1
ort.env.wasm.proxy = false
ort.env.wasm.wasmPaths = {
  mjs: local('ort-wasm-simd-threaded.mjs'),
  wasm: local('ort-wasm-simd-threaded.wasm'),
}
const asset = async (name, length, sha256) => {
  // Dedicated private Codespaces test branch only. The GitHub edge
  // authenticates same-origin assets using its cookie; no cross-origin
  // credentials or queries are transmitted.
  const privateEdge = self.location.protocol === 'https:' && self.location.hostname.endsWith('.app.github.dev')
  const response = await fetch(local(name), {credentials:privateEdge?'same-origin':'omit', redirect:'error'})
  if (!response.ok) throw Error('Local model asset unavailable')
  const data = await response.arrayBuffer()
  if (data.byteLength !== length) throw Error('Unexpected model asset size')
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', data))
  if (Array.from(digest, x => x.toString(16).padStart(2,'0')).join('') !== sha256) throw Error('Model integrity mismatch')
  return data
}
let busy = false
let session, tokenizer
async function initialize() {
    if (session) return
    const [tokenizerData, configData, model] = await Promise.all([
      asset('tokenizer.json',711661,'da0e79933b9ed51798a3ae27893d3c5fa4a201126cef75586296df9b4d2c62a0'),
      asset('tokenizer_config.json',366,'9261e7d79b44c8195c1cada2b453e55b00aeb81e907a6664974b4d7776172ab3'),
      asset('model_quantized.onnx',22972370,'afdb6f1a0e45b715d0bb9b11772f032c399babd23bfc31fed1c170afc848bdb1'),
    ])
    const decode = buffer => JSON.parse(new TextDecoder().decode(buffer))
    tokenizer = new Tokenizer(decode(tokenizerData), decode(configData))
    session = await ort.InferenceSession.create(model, {executionProviders:['wasm'], graphOptimizationLevel:'all'})
}
self.onmessage = async ({data}) => {
  if (busy) return
  busy = true
  const {requestId, query, candidates} = data
  try {
    if (!Number.isSafeInteger(requestId) || typeof query !== 'string' || !query.trim() || query.length > 600 ||
        !Array.isArray(candidates) || candidates.length < 1 || candidates.length > 90 ||
        candidates.some(c => !c || typeof c.text !== 'string' || c.text.length > 2162)) throw Error('Invalid input')
    async function embed(text) {
      // The pinned BERT model uses [CLS]/[SEP]. Preserve SEP on right truncation.
      const ids = [101, ...tokenizer.encode(text,{add_special_tokens:false}).ids.slice(0,126),102]
      const n = ids.length
      const tensor = xs => new ort.Tensor('int64', BigInt64Array.from(xs,BigInt),[1,n])
      const inputs = {input_ids:tensor(ids),attention_mask:tensor(Array(n).fill(1)),token_type_ids:tensor(Array(n).fill(0))}
      let out
      try {
      out = await session.run(inputs)
      const hidden = out.last_hidden_state
      if (!hidden || hidden.dims.join(',') !== '1,'+n+',384') throw Error('Unexpected model output')
      const vector = new Float64Array(384)
      for (let t=0;t<n;t++) for (let i=0;i<384;i++) vector[i]+=hidden.data[t*384+i]/n
      const norm = Math.hypot(...vector)
      if (!Number.isFinite(norm) || norm===0) throw Error('Invalid embedding')
      return vector.map(x=>x/norm)
      } finally {
        for (const item of Object.values(inputs)) item.dispose()
        for (const item of Object.values(out ?? {})) item.dispose()
      }
    }
    // Reuse only the exact pinned model revision, normalized int8 vector, and matching text digest.
    // A bad/missing cache record cannot change the hard filters or prevent a normal search.
    async function cached(candidate) {
      const e = candidate.embedding
      if (!e || e.model !== 'minilm-l6-v2-q8-128-i8-v1' ||
          typeof e.textSha256 !== 'string' || !/^[0-9a-f]{64}$/.test(e.textSha256) ||
          typeof e.vector !== 'string' || !/^[A-Za-z0-9+/]{512}$/.test(e.vector)) return undefined
      const digest = new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(candidate.text)))
      if (Array.from(digest,x=>x.toString(16).padStart(2,'0')).join('') !== e.textSha256) return undefined
      const bytes = Int8Array.from(atob(e.vector),c=>c.charCodeAt(0))
      if (bytes.length !== 384 || bytes.includes(-128) || Math.max(...bytes.map(x=>Math.abs(x))) !== 127) return undefined
      const norm = Math.hypot(...bytes)
      if (!Number.isFinite(norm) || norm===0) return undefined
      return Float64Array.from(bytes,x=>x/norm)
    }
    // Check every cache entry before starting inference. Either score the entire
    // eligible pool on the same scale, or fall back to keyword ranking for all of it.
    // Never quietly score only the alphabetically first 30, nor run >30 uncached models.
    const vectors = await Promise.all(candidates.map(cached))
    const computedCandidates = vectors.filter(v => !v).length
    if (computedCandidates > 30) throw Error('Candidate cache incomplete')
    await initialize()
    const q = await embed(query)
    const scores=[]
    for (const [index, candidate] of candidates.entries()) {
      const v = vectors[index] ?? await embed(candidate.text)
      const score=q.reduce((sum,x,i)=>sum+x*v[i],0)
      if (!Number.isFinite(score)) throw Error('Invalid score')
      scores.push(Math.max(-1,Math.min(1,score)))
    }
    self.postMessage({requestId,scores,computedCandidates})
  } catch {
    self.postMessage({requestId,failed:true})
  } finally {
    busy = false
  }
}
