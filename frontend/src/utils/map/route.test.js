import test from 'node:test'
import assert from 'node:assert/strict'
import { route } from './route.js'

test('unequal road segments, turns and the pickup boundary', () => {
  const at = route([[0,0],[0,1],[0,1],[3,1]], [[3,1],[4,1]])
  assert.deepEqual(at(0.5), [1,1])
  assert.deepEqual(at(1), [3,1])
  assert.deepEqual(at(1.5), [3.5,1])
  assert.deepEqual(at(2), [4,1])
})

test('a driver already at the stop can wait there', () => {
  const at = route([[1,1]], [[1,1],[1,2]])
  assert.deepEqual(at(0), [1,1])
  assert.deepEqual(at(1), [1,1])
})
