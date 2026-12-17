import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  base: '/VenueLookup/',
  plugins: [react()],
  server: {
    proxy: {
      '/booking-preview-api': {
        target: 'http://127.0.0.1:8080',
        rewrite: path => path.replace(/^\/booking-preview-api/, ''),
      },
    },
  },
})
