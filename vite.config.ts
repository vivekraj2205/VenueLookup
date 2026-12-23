import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

// Default stays on the sample GitHub Pages path. Root hosting is opt-in.
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  const base = env.VITE_PUBLIC_BASE || '/VenueLookup/'
  if (!/^\/(?:[A-Za-z0-9_-]+\/)*$/.test(base)) {
    throw new Error('VITE_PUBLIC_BASE must be / or an absolute path ending in /')
  }
  return { base, plugins: [react()] }
})
