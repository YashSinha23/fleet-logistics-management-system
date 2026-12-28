import { chromium } from 'playwright-core'
import assert from 'node:assert/strict'
import { fileURLToPath } from 'node:url'

// Called by the disposable -CheckAdmin and -CheckRestart fixtures. Never use personal credentials.
let input = ''
for await (const chunk of process.stdin) input += chunk
const { email, password, driverId, pickup, delivery } = JSON.parse(input)
const dist = fileURLToPath(new URL('../dist', import.meta.url))
const browser = await chromium.launch({ channel: 'chrome', headless: true, args: ['--disable-gpu'] })
try {
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  await page.route('**/*', route => {
    const url = new URL(route.request().url())
    if (url.origin !== 'http://127.0.0.1:18090') return route.abort()
    if (url.pathname.startsWith('/api/')) return route.continue()
    if (url.pathname.startsWith('/tile/')) return route.fulfill({ body: Buffer.alloc(0) })
    return route.fulfill({ path: dist + (url.pathname === '/' ? '/index.html' : url.pathname) })
  })
  await page.goto('http://127.0.0.1:18090/')
  await page.fill('[name=email]', email)
  await page.fill('[name=password]', password)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByText('100 drivers', { exact: true }).waitFor({ timeout: 12000 })
  assert.equal(await page.locator('aside li').count(), 100)
  if (driverId) {
    await page.getByLabel('Search drivers').fill(driverId)
    await page.locator('aside li button').click()
    await page.getByText(pickup, { exact: true }).waitFor()
    await page.getByText(delivery, { exact: true }).waitFor()
    await page.getByRole('button', { name: 'Show route' }).click()
    await page.locator('[title="Pickup"]').waitFor()
    await page.locator('[title="Delivery"]').waitFor()
    assert.equal(await page.locator('.leaflet-overlay-pane path').count(), 4)
    await page.getByRole('button', { name: 'Follow driver' }).click()
    await page.getByRole('button', { name: 'Stop following' }).waitFor()
    console.log('PASS: live assigned driver lookup, both addresses, OSRM legs and follow mode')
  } else {
    assert.equal(await page.getByText('Stale GPS', { exact: true }).count(), 2)
    assert.equal(await page.getByText('Fresh GPS', { exact: true }).count(), 96)
    await page.locator('.leaflet-marker-icon[data-state]').first().waitFor()
    assert.equal(await page.locator('.leaflet-marker-icon[data-state]').count(), 98)
    assert.equal(await page.locator('.leaflet-marker-icon[data-state="STALE"]').count(), 2)
    const samples = []
    for (let i = 0; i < 5; i++) {
      const refresh = await page.waitForResponse('**/api/v1/admin/fleet', { timeout: 6000 })
      assert.equal(refresh.status(), 200)
      const body = await refresh.body()
      const { asOf } = JSON.parse(body)
      await page.waitForFunction(time => document.querySelector('aside time')?.dateTime === time, asOf)
      assert.equal(await page.locator('aside li').count(), 100)
      assert.equal(await page.locator('.leaflet-marker-icon[data-state]').count(), 98)
      samples.push({ bytes: body.length, ms: Math.round(refresh.request().timing().responseEnd) })
    }
    console.log('Fleet refresh samples (decoded bytes and HTTP duration)', samples)
    await page.getByLabel('Filter GPS').selectOption('STALE')
    await page.waitForFunction(() => document.querySelectorAll('.leaflet-marker-icon[data-state]').length === 2)
    await page.getByLabel('Filter GPS').selectOption('NO_POSITION')
    await page.locator('aside li button').first().click()
    await page.getByText('No active delivery.').waitFor()
    assert(await page.getByRole('button', { name: 'Follow driver' }).isDisabled())
    await page.getByRole('button', { name: 'Back to fleet' }).click()
    assert.equal(await page.locator('aside li').count(), 2)
  }
  await page.getByRole('button', { name: 'Sign out' }).click()
  await page.getByText('Track a delivery').waitFor()
  assert.deepEqual(errors, [])
  console.log('PASS: signed admin login, 100 drivers and sign-out')
} finally {
  await browser.close()
}
