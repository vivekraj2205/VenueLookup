import react from '@vitejs/plugin-react'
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
  const securityHeaders: Plugin[] = pilotOrigin ? [{
    name: 'pilot-static-security-headers',
    generateBundle() {
      this.emitFile({ type: 'asset', fileName: '_headers', source: `/*
  Content-Security-Policy: default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src ${pilotOrigin}; base-uri 'none'; form-action 'none'; frame-ancestors 'none'
  Referrer-Policy: no-referrer
  X-Content-Type-Options: nosniff
  X-Frame-Options: DENY
  Permissions-Policy: camera=(), microphone=(), geolocation=()
` })
    },
  }] : []
  return {
    base, plugins: [react(), ...securityHeaders],
    resolve: { alias: pilotOrigin ? [{ find: /^\.\/App\.tsx$/, replacement: fileURLToPath(new URL('./src/PilotApp.tsx', import.meta.url)) }] : [] },
  }
})
