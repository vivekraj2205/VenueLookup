import react from '@vitejs/plugin-react'
import { createHash } from 'node:crypto'
import { readFileSync, statSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { defineConfig, loadEnv, type Plugin } from 'vite'
import { hostedPilotOrigin } from './src/business/api-origin.ts'

// Default stays on the sample GitHub Pages path. Root hosting is opt-in.
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  const base = env.VITE_PUBLIC_BASE || '/VenueLookup/'
  if (!/^\/(?:[A-Za-z0-9_-]+\/)*$/.test(base)) {
    throw new Error('VITE_PUBLIC_BASE must be / or an absolute path ending in /')
  }
  if (env.VITE_PILOT_MODE && !['0', '1'].includes(env.VITE_PILOT_MODE)) {
    throw new Error('VITE_PILOT_MODE must be 0 or 1')
  }
  const pilotOrigin = env.VITE_PILOT_MODE === '1' ? hostedPilotOrigin(env.VITE_ENQUIRY_API_ORIGIN) : null
  if (env.VITE_PILOT_MODE === '1' && (!pilotOrigin || base !== '/')) {
    throw new Error('Hosted pilot requires VITE_PUBLIC_BASE=/ and an exact HTTPS VITE_ENQUIRY_API_ORIGIN')
  }
  if (env.VITE_LOCAL_SEMANTIC && !['0', '1'].includes(env.VITE_LOCAL_SEMANTIC)) {
    throw new Error('VITE_LOCAL_SEMANTIC must be 0 or 1')
  }
  const semantic = env.VITE_LOCAL_SEMANTIC === '1'
  if (semantic && !pilotOrigin) throw new Error('Local semantic assets require the isolated hosted pilot')
  const semanticAssets: Plugin[] = semantic ? [{
    name: 'verified-local-semantic-assets',
    generateBundle() {
      const directory = process.env.VENUE_SEMANTIC_ASSET_DIR
      if (!directory) throw new Error('Set VENUE_SEMANTIC_ASSET_DIR to pinned assets')
      const manifest = JSON.parse(readFileSync(new URL('./frontend-ops/semantic-assets.json', import.meta.url), 'utf8')) as Record<string, string>
      for (const [name, digest] of Object.entries(manifest)) {
        const asset = resolve(directory, name)
        if (statSync(asset).size > 25 * 1024 * 1024) throw new Error('Oversized semantic asset')
        const source = readFileSync(asset)
        if (createHash('sha256').update(source).digest('hex') !== digest) throw new Error(`Integrity check failed: ${name}`)
        this.emitFile({type:'asset',fileName:`semantic-v1/${name}`,source})
      }
      this.emitFile({type:'asset',fileName:'semantic-v1/semantic-worker-v3.mjs',
        source:readFileSync(new URL('./frontend-ops/semantic-worker.mjs', import.meta.url))})
    },
  }] : []
  const securityHeaders: Plugin[] = pilotOrigin ? [{
    name: 'pilot-static-security-headers',
    generateBundle() {
      this.emitFile({ type: 'asset', fileName: '_headers', source: `/*
  Content-Security-Policy: default-src 'none'; script-src 'self'${semantic ? " 'wasm-unsafe-eval'" : ''}; ${semantic ? "worker-src 'self'; " : ''}style-src 'self'; img-src 'self'; connect-src ${semantic ? "'self' " : ''}${pilotOrigin}; base-uri 'none'; form-action 'none'; frame-ancestors 'none'
  Referrer-Policy: no-referrer
  X-Content-Type-Options: nosniff
  X-Frame-Options: DENY
  Permissions-Policy: camera=(), microphone=(), geolocation=()
${semantic ? [...Object.keys(JSON.parse(readFileSync(new URL('./frontend-ops/semantic-assets.json', import.meta.url), 'utf8'))), 'semantic-worker-v3.mjs']
  .map(name => `/semantic-v1/${name}
  Cache-Control: public, max-age=31536000, immutable
`).join('') : ''}
` })
    },
  }] : []
  return {
    base, plugins: [react(), ...securityHeaders, ...semanticAssets],
    resolve: { alias: pilotOrigin ? [{ find: /^\.\/App\.tsx$/, replacement: fileURLToPath(new URL('./src/PilotApp.tsx', import.meta.url)) }] : [] },
  }
})
