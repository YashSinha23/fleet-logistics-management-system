import test from 'node:test'
import assert from 'node:assert/strict'
import { searchMessage } from './searchMessage.js'

test('search distinguishes loading, no matches, actual counts, failures and handoff', () => {
  assert.equal(searchMessage({ state: 'loading' }), 'Looking for nearby drivers…')
  const ready = (count) => searchMessage({ state: 'ready', candidates: Array(count) })
  assert.match(ready(0), /keep searching/)
  assert.equal(ready(1), '1 nearby driver')
  assert.equal(ready(3), '3 nearby drivers')
  assert.equal(searchMessage({ state: 'error', message: 'Retrying…' }), 'Retrying…')
  assert.equal(searchMessage({ state: 'closed' }), 'Checking the latest order status…')
})
