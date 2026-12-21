import { lazy, StrictMode, Suspense } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.tsx'
const BookingPreview = import.meta.env.DEV ? lazy(() => import('./BookingPreview.tsx')) : null

const bookingPreview = import.meta.env.DEV && new URLSearchParams(window.location.search).get('preview') === 'bookings'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    {bookingPreview && BookingPreview ? <Suspense fallback={<p>Loading booking preview…</p>}><BookingPreview /></Suspense> : <App />}
  </StrictMode>,
)
