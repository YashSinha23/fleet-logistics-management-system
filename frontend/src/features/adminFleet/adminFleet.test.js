import test from 'node:test'
import assert from 'node:assert/strict'
import { dashboardRole } from '../auth/dashboardRole.js'
import { getFleet } from './adminFleetApi.js'

function token(role) {
  return 'header.' + Buffer.from(JSON.stringify({ role })).toString('base64url') + '.signature'
}

test('only customer and admin sessions select a dashboard', () => {
  for (const role of ['CUSTOMER', 'ADMIN']) assert.equal(dashboardRole(token(role)), role)
  for (const value of [null, 'bad', 'a.bad.b', token('DISPATCHER'), token('admin'), token()]) {
    assert.throws(() => dashboardRole(value), /No dashboard/)
  }
})

test('fleet snapshot uses the admin bearer token and cancels with the session', async (t) => {
  const controller = new AbortController()
  const fetch = t.mock.method(globalThis, 'fetch', async () => Response.json({ drivers: [] }))
  assert.deepEqual(await getFleet('admin', controller.signal), { drivers: [] })
  const [path, options] = fetch.mock.calls[0].arguments
  assert.equal(path, '/api/v1/admin/fleet')
  assert.equal(options.headers.Authorization, 'Bearer admin')
  assert.equal(options.method, 'GET')
  controller.abort()
  assert.equal(options.signal.aborted, true)
})
