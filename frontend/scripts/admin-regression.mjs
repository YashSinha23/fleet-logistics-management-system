import { chromium } from 'playwright-core'
import assert from 'node:assert/strict'
import { fileURLToPath } from 'node:url'

const dist = fileURLToPath(new URL('../dist', import.meta.url))
const token = role => 'test.' + Buffer.from(JSON.stringify({ role })).toString('base64url') + '.signature'
const browser = await chromium.launch({ channel: 'chrome', headless: true, args: ['--disable-gpu'] })

function snapshot(count) {
  return {
    asOf: new Date().toISOString(), totalDrivers: count,
    byActivity: { WAITING: count }, byGpsHealth: { NO_POSITION: count },
    drivers: Array.from({ length: count }, (_, i) => ({
      driverId: String(i), displayName: 'Driver ' + (i + 1), activity: 'WAITING', gpsHealth: 'NO_POSITION',
    })),
  }
}

async function run(width) {
  const page = await browser.newPage({ viewport: { width, height: width < 500 ? 740 : 910 } })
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
    if (calls === 2) return route.fulfill({ status: 503 })
    if (calls === 4) return route.fulfill({ status: width < 500 ? 401 : 403 })
    return route.fulfill({ json: snapshot(calls === 3 ? 0 : 100) })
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
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true)
  await see('Fleet update unavailable. Retrying…')
  await see('100 drivers')
  await see('No drivers in the fleet yet.')
  await see(width < 500 ? 'Session expired. Sign in again.' : 'This account cannot perform that action.')
  assert.equal(await page.locator('aside h1').count(), 0)
  await page.waitForTimeout(2300)
  assert.equal(calls, 4)
  await click('Sign out')
  await see('Track a delivery')
  await page.fill('[name=email]', 'admin@example.test')
  await page.fill('[name=password]', 'Examplepass123!')
  await click('Sign in')
  await see('100 drivers')
  await click('Sign out')
  await see('Track a delivery')
  await page.waitForTimeout(2300)
  assert.equal(calls, 5)
  assert.deepEqual(errors, [])
  console.log(width, 'PASS admin routing, list, retry, empty fleet, access loss and logout')
  await page.close()
}

try {
  await Promise.all([320, 390, 768, 1440].map(run))
} finally {
  await browser.close()
}
