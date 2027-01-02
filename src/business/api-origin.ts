export function accountApiOrigin(configured?: string): string | null {
  if (!configured) return null
  try {
    const url = new URL(configured)
    const local = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
    if ((url.protocol !== 'https:' && !(local && url.protocol === 'http:')) ||
        url.username || url.password || url.pathname !== '/' || url.search || url.hash) return null
    return url.origin
  } catch {
    return null
  }
}

// The hosted UI must never transmit credentials to an insecure or missing origin.
// Loopback HTTP is permitted only by the optional legacy demo preview.
export function hostedPilotOrigin(configured?: string): string | null {
  const origin = accountApiOrigin(configured)
  return origin?.startsWith('https://') ? origin : null
}
