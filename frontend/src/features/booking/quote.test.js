import test from 'node:test'
import assert from 'node:assert/strict'
import { validQuote, money, miles, etaRange } from './quote.js'
import { quoteFor, stops } from '../../../scripts/booking-fixtures.mjs'

const request = { ...stops, recipient: { type: 'SELF' } }
const quote = quoteFor(request)

test('formats server cents, miles and upward-rounded ETA bounds', () => {
  assert.equal(money(682), '$6.82')
  assert.equal(money(500), '$5.00')
  assert.equal(miles(1467.9), '0.91')
  assert.equal(etaRange(quote.eta), '6–17 min')
  assert.equal(etaRange({ minimumSeconds: 301, maximumSeconds: 360 }), '6 min')
})

test('accepts normalized SELF and OTHER recipients for the requested stops', () => {
  assert.ok(validQuote(quote, request))
  const other = { ...request, recipient: { type: 'OTHER', fullName: 'Sam Lee' } }
  assert.ok(validQuote(quoteFor(other), other))
  assert.ok(!validQuote(quote, other))
})

test('rejects quotes for different stops, notes or recipient names', () => {
  assert.ok(!validQuote(quote, { ...request, pickup: stops.delivery }))
  assert.ok(!validQuote(quote, { ...request, delivery: { ...stops.delivery, instructions: 'Wait' } }))
  assert.ok(!validQuote({ ...quote, recipient: { type: 'SELF', fullName: 'Someone else' } }, request))
})

test('malformed totals, distances and arrival windows cannot enable booking', () => {
  for (const invalid of [null, {}, { ...quote, distanceMeters: 0 }, { ...quote, durationSeconds: -1 }, { ...quote, eta: null },
    { ...quote, eta: { minimumSeconds: 120, maximumSeconds: 60 } },
    { ...quote, pricing: { ...quote.pricing, totalCents: 1 } },
    { ...quote, pricing: { ...quote.pricing, currency: 'EUR' } }]) {
    assert.ok(!validQuote(invalid, request))
  }
})
