import test from 'node:test'
import assert from 'node:assert/strict'
import { hasFix, canInterpolate } from './vehicle.js'

function driver(seconds, gpsHealth = 'FRESH') {
  return {
    gpsHealth,
    position: { latitude: 40.77, longitude: -73.97, recordedAt: new Date(seconds * 1000).toISOString() },
  }
}

test('plot valid fresh and stale points, never missing or malformed positions', () => {
  assert(hasFix(driver(0)))
  assert(hasFix(driver(0, 'STALE')))
  assert(!hasFix(driver(0, 'NO_POSITION')))
  assert(!hasFix({ gpsHealth: 'FRESH', position: null }))
  assert(!hasFix({ gpsHealth: 'FRESH', position: { latitude: 91, longitude: 0 } }))
})

test('only nearby moving fixes interpolate, including the distance and time boundaries', () => {
  assert(canInterpolate(driver(0), driver(10), 250))
  assert(!canInterpolate(driver(0), driver(11), 10))
  assert(!canInterpolate(driver(0), driver(1), 251))
  assert(!canInterpolate(driver(0), driver(1), 0))
  assert(!canInterpolate(driver(0), driver(0), 10))
  assert(!canInterpolate(driver(2), driver(1), 10))
})

test('freeze on lost GPS and jump directly to the first recovered point', () => {
  assert(!canInterpolate(driver(0), driver(1, 'STALE'), 10))
  assert(!canInterpolate(driver(0, 'STALE'), driver(1), 10))
})
