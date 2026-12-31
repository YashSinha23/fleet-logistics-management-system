import { captureFailure } from './browser-diagnostics.mjs'
import { chromium } from 'playwright-core'
import assert from 'node:assert/strict'
import { fileURLToPath } from 'node:url'

const dist = fileURLToPath(new URL('../dist', import.meta.url))
const token = role => 'test.' + Buffer.from(JSON.stringify({ role })).toString('base64url') + '.signature'
const browser = await chromium.launch({ channel: 'chrome', headless: true, args: ['--disable-gpu'] })

function snapshot(count, step) {
  const data = {
    asOf: new Date().toISOString(), totalDrivers: count,
    byActivity: { WAITING: count }, byGpsHealth: { NO_POSITION: count },
    drivers: Array.from({ length: count }, (_, i) => ({
      driverId: String(i), displayName: 'Driver ' + (i + 1), activity: 'WAITING', gpsHealth: 'NO_POSITION',
    })),
  }
  if (count) {
    data.drivers[0] = {
      ...data.drivers[0], activity: step === 1 ? 'ROAMING' : 'REPOSITIONING', gpsHealth: 'FRESH',
      position: { latitude: 40.75, longitude: step === 1 ? -73.99 : -73.988, recordedAt: data.asOf },
    }
    data.drivers[1] = {
      ...data.drivers[1], activity: 'DELIVERING', gpsHealth: 'STALE',
      position: { latitude: 40.751, longitude: -73.989, recordedAt: '2026-01-01T00:00:00Z' },
    }
    data.byActivity = { WAITING: count - 2, DELIVERING: 1, [data.drivers[0].activity]: 1 }
    data.byGpsHealth = { FRESH: 1, STALE: 1, NO_POSITION: count - 2 }
  }
  return data
}

async function run(width) {
  const page = await browser.newPage({ viewport: { width, height: width < 500 ? 740 : 910 } })
  const reduced = width < 500
  await page.emulateMedia({ reducedMotion: reduced ? 'reduce' : 'no-preference' })
  page.setDefaultTimeout(10000)
  const errors = []
  let role = 'DISPATCHER', calls = 0
  page.on('pageerror', error => errors.push(error.message))
  await page.route('**/*', async route => {
    const request = route.request()
    const path = new URL(request.url()).pathname
    if (path.startsWith('/tile/')) return route.fulfill({ body: Buffer.alloc(0) })
    if (!path.startsWith('/api/'))
      return route.fulfill({ path: dist + (path === '/' ? '/index.html' : path) })
    if (path === '/api/v1/auth/login') return route.fulfill({ json: { accessToken: token(role) } })
    if (path !== '/api/v1/admin/fleet' || request.headers().authorization !== 'Bearer ' + token('ADMIN')) {
      errors.push(path)
      return route.fulfill({ status: 403 })
    }
    calls++
    if (calls === 3) return route.fulfill({ status: 503 })
    if (calls === 5) return route.fulfill({ status: width < 500 ? 401 : 403 })
    return route.fulfill({ json: snapshot(calls === 4 ? 0 : 100, calls) })
  })
  const see = text => page.getByText(text, { exact: true }).waitFor()
  const click = name => page.getByRole('button', { name, exact: true }).click()
  await page.goto('http://127.0.0.1:14787/')
  await page.fill('[name=email]', 'admin@example.test')
  await page.fill('[name=password]', 'Examplepass123!')
  await click('Sign in')
  await see('No dashboard is available for this account.')
  assert.equal(calls, 0)
  role = 'ADMIN'
  await click('Sign in')
  await see('100 drivers')
  await page.getByLabel('Manhattan fleet map').waitFor()
  assert.equal(await page.locator('aside li').count(), 100)
  if (width > 750) {
    await page.setViewportSize({ width, height: 520 })
    await page.evaluate(() => window.scrollTo(0, 220))
    assert.ok(await page.evaluate(() => scrollY > 0))
    assert.equal((await page.locator('main > header').boundingBox()).y, 0)
    assert.ok((await page.getByText('FLEET OVERVIEW').boundingBox()).y >= 68)
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.setViewportSize({ width, height: 910 })
    const drivers = page.getByLabel('Fleet drivers')
    assert.ok(await drivers.evaluate(list => {
      list.scrollTop = 100
      const scrolls = list.scrollTop > 0
      list.scrollTop = 0
      return scrolls && getComputedStyle(list).scrollbarWidth === 'none'
    }))
  }
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true)
  const pins = page.locator('.leaflet-marker-icon[data-state]')
  const stale = page.locator('[data-gps="STALE"].leaflet-marker-icon')
  const moving = page.locator('[data-state="ROAMING"].leaflet-marker-icon')
  await moving.waitFor()
  assert.equal(await pins.count(), 2)
  const startX = (await moving.boundingBox()).x
  assert.equal(await stale.getAttribute('data-state'), 'DELIVERING')
  assert.equal(await stale.evaluate(el => getComputedStyle(el, '::after').backgroundColor), 'rgb(119, 129, 138)')
  const staleX = (await stale.boundingBox()).x
  const updated = page.locator('[data-state="REPOSITIONING"].leaflet-marker-icon')
  await updated.waitFor()
  assert.match(await updated.locator('svg').getAttribute('style'), /rotate\(90deg\)/)
  await page.waitForTimeout(350)
  const midX = (await updated.boundingBox()).x
  await see('Fleet update unavailable. Retrying…')
  const endX = (await updated.boundingBox()).x
  assert(endX > startX)
  assert(reduced ? midX === endX : midX > startX && midX < endX)
  assert.equal((await stale.boundingBox()).x, staleX)
  assert.equal(await pins.count(), 2)
  await see('100 drivers')
  await see('No drivers in the fleet yet.')
  await pins.first().waitFor({ state: 'detached' })
  await see(width < 500 ? 'Session expired. Sign in again.' : 'This account cannot perform that action.')
  assert.equal(await page.locator('aside h1').count(), width < 500 ? 1 : 0)
  await page.waitForTimeout(2300)
  assert.equal(calls, 5)
  if (width >= 500) await click('Sign out')
  await see('Track a delivery')
  await page.fill('[name=email]', 'admin@example.test')
  await page.fill('[name=password]', 'Examplepass123!')
  await click('Sign in')
  await see('100 drivers')
  await click('Sign out')
  await see('Track a delivery')
  await page.waitForTimeout(2300)
  assert.equal(calls, 6)
  assert.deepEqual(errors, [])
  console.log(width, 'PASS admin routing, list, retry, empty fleet, access loss and logout')
  await page.close()
}

try {
  await Promise.all([320, 390, 768, 1440].map(run))
} catch (error) {
  await captureFailure(browser, import.meta.url).catch(failure => console.warn('Diagnostics unavailable', failure))
  throw error
} finally {
  await browser.close()
}
