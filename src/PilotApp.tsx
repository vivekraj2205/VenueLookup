import { AccountEnquiryPanel } from './AccountEnquiryPanel'
import { hostedPilotOrigin } from './business/account-enquiry'
import './PilotApp.css'

export default function PilotApp() {
  const ready = hostedPilotOrigin(import.meta.env.VITE_ENQUIRY_API_ORIGIN)
  return <div className="pilot-shell">
    <header className="pilot-header"><a href="#main" className="pilot-brand">Venue<span>Lookup</span></a><span className="pilot-tag">Search &amp; enquiry pilot</span></header>
    <main id="main" className="pilot-main">
      <div className="pilot-hero">
        <div className="eyebrow">MAKE ROOM FOR WHAT MATTERS</div>
        <h1>Find the right space.<br /><em>Know what fits.</em></h1>
        <p>Match your event requirements against catalogue facts. Review what is supported, what needs confirmation, and save a private enquiry when you are ready.</p>
        <ul className="pilot-promises"><li>Search without an account</li><li>Published facts and sources</li><li>No reservations or payments</li></ul>
      </div>
      {ready ? <AccountEnquiryPanel /> : <p role="alert">The venue catalogue is unavailable. No demo listings are substituted. Please try again later.</p>}
      <aside className="pilot-notice" aria-label="Privacy and limitations"><h2>Know before you enquire</h2>
        <p>Published details may change. Venue availability, total cost and any unverified requirements must be confirmed independently. Your account and private draft are not a reservation. Internal review and optional verified-owner sharing each require your permission. The description is interpreted locally, not sent to an AI provider.</p>
        <p>Account sessions are held in memory and expire after 15 minutes. Avoid including personal information in event descriptions. You can withdraw an internal review, revoke owner access, delete your draft or delete your customer account.</p>
      </aside>
    </main>
    <footer className="pilot-footer">VenueLookup · Limited search and enquiry pilot</footer>
  </div>
}
