import { strict as assert } from 'node:assert'
import { test } from 'node:test'
import { PreviewError, request } from '../src/api/booking-preview.ts'

test('booking preview posts the server venue ID and bearer token without demo/payment data', async (t) => {
  const mock = t.mock.method(globalThis, 'fetch', async () => Response.json({ reference: 'VL-TEST' }, { status: 201 }))
  const body = { venueId: '9c60131b-ecf3-4f8d-92cb-80ed6ed9ce10', date: '2027-01-01', start: '10:00', end: '12:00', guests: 10, event: 'Birthday', message: '' }
  assert.deepEqual(await request('/bookings', { token: 'test-only', body }), { reference: 'VL-TEST' })
  const [url, params] = mock.mock.calls[0].arguments as unknown as [string, RequestInit]
  assert.equal(url, '/booking-preview-api/api/v1/bookings')
  assert.equal(params.method, 'POST')
  assert.equal((params.headers as Record<string, string>).Authorization, 'Bearer test-only')
  assert.deepEqual(JSON.parse(String(params.body)), body)
})

test('booking preview keeps server error status and message', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => Response.json({ message: 'Session expired' }, { status: 401 }))
  await assert.rejects(request('/bookings/mine'), (e: unknown) => e instanceof PreviewError && e.status === 401 && e.message === 'Session expired')
})
