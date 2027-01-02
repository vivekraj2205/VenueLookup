import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
// Vite selects the standalone pilot entry at build time; default is the sample app.
import App from './App.tsx'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
