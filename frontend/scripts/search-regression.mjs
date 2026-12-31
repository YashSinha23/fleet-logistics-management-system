import { captureFailure } from './browser-diagnostics.mjs'
import { chromium } from 'playwright-core'
import assert from 'node:assert/strict'
import { fileURLToPath } from 'node:url'

// Intercept every request, including the production build, so no real orders are changed.
const customerToken = 'test.' + Buffer.from(JSON.stringify({ role: 'CUSTOMER' })).toString('base64url') + '.signature'
const dist = fileURLToPath(new URL('../dist', import.meta.url))

function responseGate() {
  let resolve
  const promise = new Promise((release) => {
    resolve = release
  })
  return { promise, resolve }
}

const browser = await chromium.launch({
  channel: 'chrome',
  headless: true,
  args: ['--disable-gpu'],
})
try {
  async function run(width) {
    const page = await browser.newPage({
      viewport: { width, height: width < 500 ? 740 : 910 },
      reducedMotion: 'reduce',
    })
    page.setDefaultTimeout(9500)
    const errors = [],
      calls = []
    page.on('pageerror', (e) => errors.push(e.message))
    const sample = {
      pickup: { address: 'Midtown pickup', latitude: 40.758, longitude: -73.98 },
      delivery: { address: 'Empire State Building', latitude: 40.7484, longitude: -73.9857 },
    }
    const orders = [
      'cancel',
      'race',
      'fail',
      'none',
      'handoff',
      'stale',
      'terminal',
      'far',
      'denied',
    ].map((id) => ({ ...sample, id, status: 'PENDING' }))
    const near = [
      { markerId: '1', latitude: 40.751, longitude: -73.982 },
      { markerId: '2', latitude: 40.763, longitude: -73.984 },
    ]
    const pendingCancel = responseGate()
    const pendingStatus = responseGate()
    let failed = false,
      closed = false,
      handoff = 0,
      stale = 0
    const pause = (ms) => new Promise((route) => setTimeout(route, ms))
    // Each order ID models one response sequence, including delayed tracking after cancellation.
    await page.route('**/*', async (route) => {
      const req = route.request(),
        path = new URL(req.url()).pathname
      if (path.startsWith('/tile/')) return route.fulfill({ body: Buffer.alloc(0) })
      if (!path.startsWith('/api/'))
        return route.fulfill({ path: dist + (path === '/' ? '/index.html' : path) })
      if (path.endsWith('/login')) return route.fulfill({ json: { accessToken: customerToken } })
      assert.equal(req.headers().authorization, 'Bearer ' + customerToken)
      if (path.endsWith('/auth/me')) return route.fulfill({ json: { fullName: 'Test Customer' } })
      calls.push(path)
      if (path.endsWith('/orders')) return route.fulfill({ json: orders })
      const [, , , , id, action] = path.split('/'),
        order = orders.find((o) => o.id === id)
      const reply = (status, json = {}) => route.fulfill({ status, json })
      if (action === 'cancel') {
        assert.equal(req.method(), 'POST')
        assert.equal(req.postData(), null)
        if (id === 'cancel') await pendingCancel.promise
        if (id === 'race') {
          order.status = 'ASSIGNED'
          return reply(409)
        }
        if (id === 'fail' && !failed) {
          failed = true
          return reply(503)
        }
        order.status = 'CANCELLED'
        return reply(200, order)
      }
      if (action === 'driver-candidates') {
        if (id === 'far')
          return reply(200, {
            candidates: [
              { markerId: 'left', latitude: 40.758, longitude: -74.038 },
              { markerId: 'right', latitude: 40.758, longitude: -73.922 },
            ],
          })
        if (id === 'none') return reply(200, { candidates: [] })
        if (id === 'terminal') return reply(401)
        if (id === 'handoff' && ++handoff > 1) {
          closed = true
          return reply(409)
        }
        if (id === 'stale' && ++stale === 1) return reply(503)
        return reply(200, { candidates: id === 'fail' ? near.slice(0, 1) : near })
      }
      if (id === 'denied') return reply(403)
      if (id === 'handoff' && closed) {
        await pendingStatus.promise
        order.status = 'ASSIGNED'
      }
      if (id === 'cancel') {
        const data = JSON.stringify({ order })
        await pause(1400)
        return route.fulfill({ body: data, contentType: 'application/json' })
      }
      return reply(200, { order })
    })
    const see = (t) => page.getByText(t, { exact: true }).waitFor(),
      click = (t) => page.getByRole('button', { name: t, exact: true }).click()
    const select = (id) => page.selectOption('select', id)
    const fits = async () =>
      assert(
        await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
        'overflow ' + width,
      )
    const cancel = async () => {
      await click('Cancel order')
      await fits()
      await click('Confirm cancellation')
    }
    await page.goto('http://127.0.0.1:14787/')
    await page.fill('[name=email]', 'me@example.test')
    await page.fill('[name=password]', 'Examplepass123!')
    await click('Sign in')
    await page.getByRole('link', { name: 'My Orders', exact: true }).click()
    await page.locator('a[href="/orders/cancel"]').click()
    await see('2 nearby drivers')
    await fits()
    // Decline confirmation first, then confirm and wait beyond the next search interval.
    await click('Cancel order')
    await click('Keep searching')
    assert(!calls.some((s) => s.endsWith('/cancel/cancel')))
    await cancel()
    await see('Cancelling order…')
    assert(await page.locator('select').isDisabled())
    pendingCancel.resolve()
    await see('Cancelled')
    const len = calls.length
    await pause(2400)
    assert.equal(calls.length, len)
    assert.equal(await page.locator('[title="Nearby driver"]').count(), 0)
    await select('race')
    await see('2 nearby drivers')
    await cancel()
    await see('Heading to pickup')
    assert.equal(await page.getByText('Cancel order').count(), 0)
    assert.equal(await page.locator('[title="Nearby driver"]').count(), 0)
    await select('fail')
    await see('1 nearby driver')
    await cancel()
    await page.getByText(/Cancellation could not/).waitFor()
    await cancel()
    await see('Cancelled')
    await select('none')
    await page.getByText(/No available drivers/).waitFor()
    await fits()
    await select('handoff')
    await see('2 nearby drivers')

    await see('Checking the latest order status…')
    pendingStatus.resolve()
    await see('Heading to pickup')
    await select('stale')
    await see('Nearby drivers unavailable. Retrying…')
    await see('2 nearby drivers')
    await select('terminal')
    await see('Session expired. Sign in again.')
    await fits()
    await pause(2200)
    assert.equal(calls.filter((c) => c.endsWith('/terminal/driver-candidates')).length, 1)
    assert.equal(await page.getByText('Cancel order').count(), 0)
    await see('Track a delivery')
    await page.fill('[name=email]', 'me@example.test')
    await page.fill('[name=password]', 'Examplepass123!')
    await click('Sign in')
    await page.getByRole('link', { name: 'My Orders', exact: true }).click()
    await page.locator('a[href="/orders/cancel"]').click()
    await select('denied')
    await see('Tracking unavailable')
    await see('This account cannot perform that action.')
    // Opposite edges of the pickup radius must fit, even before logout at zoom 11.
    await select('far')
    await see('2 nearby drivers')
    await pause(550)
    const box = await page.locator('[aria-label="Manhattan delivery route"]').boundingBox()
    for (const pin of await page.locator('[title="Nearby driver"]').all()) {
      const b = await pin.boundingBox()
      assert(b.x >= box.x && b.x + b.width <= box.x + box.width, JSON.stringify({ width, box, b }))
    }
    await page.getByRole('link', { name: 'Account', exact: true }).click()
    await click('Sign out')
    await see('Track a delivery')
    assert.deepEqual(errors, [])
    console.log(width, 'PASS cancellation, conflict, retry, handoff, stale response, session, fit')
    await page.close()
  }
  await Promise.all([320, 390, 768, 1440].map(run))
} catch (error) {
  await captureFailure(browser, import.meta.url).catch(failure => console.warn('Diagnostics unavailable', failure))
  throw error
} finally {
  await browser.close()
}
