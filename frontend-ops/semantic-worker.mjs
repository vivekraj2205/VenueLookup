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
  const response = await fetch(local(name), {credentials:'same-origin', redirect:'error'})
  if (!response.ok) throw Error('Local model asset unavailable')
  const data = await response.arrayBuffer()
  if (data.byteLength !== length) throw Error('Unexpected model asset size')
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', data))
  if (Array.from(digest, x => x.toString(16).padStart(2,'0')).join('') !== sha256) throw Error('Model integrity mismatch')
  return data
}
let used = false
self.onmessage = async ({data}) => {
  if (used) return
  used = true
  let session
  try {
    const {query, texts} = data
    if (typeof query !== 'string' || !query.trim() || query.length > 600 ||
        !Array.isArray(texts) || texts.length < 1 || texts.length > 30 ||
        texts.some(text => typeof text !== 'string' || text.length > 2162)) throw Error('Invalid input')
    const [tokenizerData, configData, model] = await Promise.all([
      asset('tokenizer.json',711661,'da0e79933b9ed51798a3ae27893d3c5fa4a201126cef75586296df9b4d2c62a0'),
      asset('tokenizer_config.json',366,'9261e7d79b44c8195c1cada2b453e55b00aeb81e907a6664974b4d7776172ab3'),
      asset('model_quantized.onnx',22972370,'afdb6f1a0e45b715d0bb9b11772f032c399babd23bfc31fed1c170afc848bdb1'),
    ])
    const decode = buffer => JSON.parse(new TextDecoder().decode(buffer))
    const tokenizer = new Tokenizer(decode(tokenizerData), decode(configData))
    session = await ort.InferenceSession.create(model, {executionProviders:['wasm'], graphOptimizationLevel:'all'})
    async function embed(text) {
      // The pinned BERT model uses [CLS]/[SEP]. Preserve SEP on right truncation.
      const ids = [101, ...tokenizer.encode(text,{add_special_tokens:false}).ids.slice(0,126),102]
      const n = ids.length
      const tensor = xs => new ort.Tensor('int64', BigInt64Array.from(xs,BigInt),[1,n])
      const out = await session.run({input_ids:tensor(ids),attention_mask:tensor(Array(n).fill(1)),token_type_ids:tensor(Array(n).fill(0))})
      const hidden = out.last_hidden_state
      if (!hidden || hidden.dims.join(',') !== '1,'+n+',384') throw Error('Unexpected model output')
      const vector = new Float64Array(384)
      for (let t=0;t<n;t++) for (let i=0;i<384;i++) vector[i]+=hidden.data[t*384+i]/n
      const norm = Math.hypot(...vector)
      if (!Number.isFinite(norm) || norm===0) throw Error('Invalid embedding')
      return vector.map(x=>x/norm)
    }
    const q = await embed(query)
    const scores=[]
    for (const text of texts) {
      const v=await embed(text)
      const score=q.reduce((sum,x,i)=>sum+x*v[i],0)
      if (!Number.isFinite(score)) throw Error('Invalid score')
      scores.push(Math.max(-1,Math.min(1,score)))
    }
    self.postMessage({scores})
  } catch {
    self.postMessage({failed:true})
  } finally {
    if (session) await session.release()
  }
}
