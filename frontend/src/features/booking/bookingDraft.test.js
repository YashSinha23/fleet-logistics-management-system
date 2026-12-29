import test from 'node:test'
import assert from 'node:assert/strict'
import { bookingRequest, reconcileDetails } from './bookingDraft.js'

const pickup = { address: 'Midtown', latitude: 40.758, longitude: -73.98 }
const delivery = { address: 'Chelsea', latitude: 40.745, longitude: -73.995 }
const details = {
  type: 'SELF', name: 'Unused name',
  pickup: { address: pickup.address, unit: ' 4B ', instructions: ' ' },
  delivery: { address: delivery.address, instructions: 'Ring once' },
}

test('SELF sends no retained OTHER name or blank fields', () => {
  assert.deepEqual(bookingRequest({ pickup, delivery }, details), {
    pickup: { ...pickup, unit: '4B' }, delivery: { ...delivery, instructions: 'Ring once' },
    recipient: { type: 'SELF' },
  })
})

test('editing or adjusting a pin at the same address preserves the notes', () => {
  assert.equal(reconcileDetails(details, { pickup: { address: 'Mid' }, delivery }), details)
  assert.equal(reconcileDetails(details, { pickup: { ...pickup, address: ' MIDTOWN ' }, delivery }), details)
})

test('declining an address change preserves the original draft', () => {
  assert.equal(reconcileDetails(details, { pickup: delivery }, () => false), null)
  assert.equal(details.pickup.unit, ' 4B ')
})

test('accepting an address change clears only affected notes', () => {
  const next = reconcileDetails(details, { pickup: delivery }, () => true)
  assert.equal(next.pickup, undefined)
  assert.equal(next.delivery, details.delivery)
  assert.equal(next.name, details.name)
})
