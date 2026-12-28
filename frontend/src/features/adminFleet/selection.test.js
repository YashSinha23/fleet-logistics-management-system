import test from 'node:test'
import assert from 'node:assert/strict'
import { getDriver, getTrip } from './adminFleetApi.js'
import { filterDrivers, matchesAssignment } from './useSelectedDriver.js'

test('driver query, activity and GPS filters intersect without dropping list-only drivers', () => {
  const driver = { driverId: 'abcd', displayName: 'Alice', activity: 'WAITING', gpsHealth: 'NO_POSITION' }
  assert.deepEqual(filterDrivers([driver], '  ALI ', 'WAITING', 'NO_POSITION'), [driver])
  assert.deepEqual(filterDrivers([driver], 'BCD', '', ''), [driver])
  assert.deepEqual(filterDrivers([driver], 'alice', '', 'FRESH'), [])
  assert.deepEqual(filterDrivers([driver], '', 'ON_BREAK', ''), [])
})

test('trip display requires matching driver, order and assignment', () => {
  const driver = { driverId: 'd' }
  const assignment = { assignmentId: 'a', orderId: 'o' }
  const details = { driver, assignment }
  const trip = { ...driver, assignment }
  assert(matchesAssignment('d', details, trip))
  assert(!matchesAssignment('other', details, trip))
  assert(!matchesAssignment('d', details, { ...trip, driverId: 'other' }))
  assert(!matchesAssignment('d', details, null))
  for (const key of ['assignmentId', 'orderId']) {
    assert(!matchesAssignment('d', details, { ...trip, assignment: { ...assignment, [key]: 'old' } }))
  }
})

test('idle trip returns null, driver reads carry the token and conflicts retain their code', async t => {
  const responses = [Response.json({ available: true }), new Response(null, { status: 204 }), new Response(null, { status: 409 })]
  const fetch = t.mock.method(globalThis, 'fetch', async () => responses.shift())
  assert.equal((await getDriver('admin', 'abc')).available, true)
  assert.equal(await getTrip('admin', 'abc'), null)
  await assert.rejects(getTrip('admin', 'abc'), { code: 409 })
  assert.deepEqual(fetch.mock.calls.map(c => c.arguments[0]), [
    '/api/v1/admin/fleet/drivers/abc', '/api/v1/admin/fleet/drivers/abc/trip', '/api/v1/admin/fleet/drivers/abc/trip',
  ])
  for (const call of fetch.mock.calls) assert.equal(call.arguments[1].headers.Authorization, 'Bearer admin')
})
