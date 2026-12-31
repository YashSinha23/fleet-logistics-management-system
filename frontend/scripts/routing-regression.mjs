import { captureFailure, watchNavigation } from './browser-diagnostics.mjs'
import { checkHeader } from './check-header.mjs'
import { locationFixture, quoteFor } from './booking-fixtures.mjs'
import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'
import { preview } from 'vite'

const server = await preview({ preview: { host: '127.0.0.1', port: 0 } })
const origin = 'http://127.0.0.1:' + server.httpServer.address().port
const browser = await chromium.launch({ channel: 'chrome', headless: true })
const orders = ['one', 'two'].map(id => ({
  id, status: 'DELIVERED',
  pickup: { address: 'Pickup', latitude: 40.75, longitude: -73.98 },
  delivery: { address: id, latitude: 40.76, longitude: -73.99 },
}))

async function check(width) {
  const page = await browser.newPage({ viewport: { width, height: 800 } })
  watchNavigation(page)
  page.setDefaultTimeout(7000)
  const errors = []
  const calls = []
  let role = 'CUSTOMER'
  let exp
  page.on('pageerror', error => errors.push(error.stack))
  await page.route('**/tile/**', route => route.fulfill({ body: Buffer.alloc(0) }))
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname
    calls.push(path)
    if (path === '/api/v1/orders/quote') return route.fulfill({ json: quoteFor(route.request().postDataJSON(), 'María Rivera') })
    if (path.startsWith('/api/v1/orders/locations/')) return locationFixture(route)
    if (path.endsWith('/login')) {
      const claims = Buffer.from(JSON.stringify({ role, exp })).toString('base64url')
      return route.fulfill({ json: { accessToken: 'test.' + claims + '.signature' } })
    }
    if (path === '/api/v1/auth/me') return route.fulfill({ json: { fullName: 'María Rivera', email: 'me@example.test', profileComplete: true } })
    if (path === '/api/v1/orders') {
      if (route.request().method() === 'POST') return route.fulfill({ status: 201, json: orders[0] })
      const older = new URL(route.request().url()).searchParams.get('page') === '1'
      const more = Array.from({ length: 18 }, (_, index) => ({ ...orders[0], id: 'extra-' + index }))
      return route.fulfill({ json: older ? [orders[1]] : [...orders, ...more] })
    }
    if (path.startsWith('/api/v1/tracking/')) {
      const order = orders.find(item => path.endsWith('/' + item.id))
      return order ? route.fulfill({ json: { order } }) : route.fulfill({ status: 404 })
    }
    if (path === '/api/v1/admin/fleet') return route.fulfill({ json: {
      asOf: new Date().toISOString(), totalDrivers: 0, byActivity: {}, byGpsHealth: {}, drivers: [],
    } })
    errors.push(path)
    return route.fulfill({ status: 404 })
  })
  async function at(path) {
    await page.waitForURL(origin + path)
    if (path === '/login' || path === '/register') {
      const name = path === '/login' ? 'Sign in' : 'Create account'
      await page.getByRole('button', { name, exact: true }).waitFor()
    }
  }
  const click = name => page.getByRole('button', { name, exact: true }).click()
  const link = name => page.getByRole('link', { name, exact: true }).click()
  // Exercise routes that are intentionally absent from this role's navigation.
  const visit = path => page.evaluate(url => {
    history.pushState(null, '', url)
    dispatchEvent(new PopStateEvent('popstate'))
  }, path)
  async function signIn() {
    await page.fill('[name=email]', 'test@example.test')
    await page.fill('[name=password]', 'SamplePassword123!')
    await click('Sign in')
  }
  for (const path of ['/', '/account', '/orders/one', '/admin/fleet', '/unknown']) {
    await page.goto(origin + path)
    await at('/login')
  }
  assert.deepEqual(calls, [])
  await click('Create a customer account')
  await at('/register')
  await page.locator('[name=fullName]').waitFor()
  await page.goBack()
  await at('/login')
  await page.goForward()
  await at('/register')
  await click('Already registered? Sign in')
  await signIn()
  await at('/book')
  await page.getByText('MR', { exact: true }).waitFor()
  const nav = page.getByRole('navigation', { name: 'Customer' })
  assert.equal(await nav.getByRole('link').count(), 4)
  assert.equal(await nav.evaluate(el => getComputedStyle(el).position), width <= 750 ? 'fixed' : 'static')
  assert.equal(await nav.locator('[aria-current]').innerText(), 'Book Delivery')
  await link('Account')
  await at('/account')
  await page.getByText('me@example.test').first().waitFor()
  await link('Home')
  await at('/book')
  if (width <= 750) {
    await page.waitForFunction(() => window.scrollY === 0)
    const action = await page.getByRole('button', { name: 'Continue' }).boundingBox()
    const bar = await nav.boundingBox()
    assert.ok(action.y + action.height <= bar.y, 'Booking action covered by bottom bar')
    assert.equal(bar.y + bar.height, 800)
  }
  await click('Shuffle')
  await click('Continue')
  await click('Review delivery')
  await click('Book delivery')
  await at('/orders/one')
  await link('My Orders')
  await at('/orders')
  await nav.locator('a[href="/orders"][aria-current]').waitFor()
  assert.equal(await nav.locator('[aria-current]').innerText(), 'My Orders')
  const card = page.locator('a[href="/orders/one"]')
  await card.waitFor()
  await checkHeader(page)
  assert.equal(await card.evaluate(el => getComputedStyle(el).backgroundColor), 'rgb(232, 210, 181)')
  assert.equal(await page.evaluate(() => getComputedStyle(document.documentElement).scrollbarWidth), 'none')
  await click('Older')
  await at('/orders?page=1')
  await page.locator('a[href="/orders/two?page=1"]').click()
  await at('/orders/two?page=1')
  await link('← My Orders')
  await at('/orders?page=1')
  await click('Newer')
  await at('/orders')
  await page.locator('a[href="/orders/one"]').click()
  await page.selectOption('select', 'two')
  await at('/orders/two')
  await page.goBack()
  await at('/orders/one')
  await page.waitForFunction(() => document.querySelector('select')?.value === 'one')
  await page.goForward()
  await at('/orders/two')
  await page.waitForFunction(() => document.querySelector('select')?.value === 'two')
  await visit('/orders/missing')
  await page.getByText('Tracking unavailable').waitFor()
  await visit('/orders')
  await at('/orders')
  await nav.locator('a[href="/orders"][aria-current]').waitFor()
  assert.equal(await nav.locator('[aria-current]').innerText(), 'My Orders')
  await link('Book Delivery')
  await at('/book')
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  for (const path of ['/home', '/admin/fleet', '/unknown', '/login']) {
    await visit(path)
    await at('/book')
  }
  assert.ok(!calls.some(path => path.includes('/admin/')))
  await page.reload()
  await at('/login')
  role = 'ADMIN'
  await signIn()
  await at('/admin/fleet')
  await page.getByText('No drivers in the fleet yet.').waitFor()
  assert.equal(await nav.count(), 0)
  await visit('/orders')
  await at('/admin/fleet')
  await click('Sign out')
  await at('/login')
  // Observe a real traversal so the pre-existing /login URL cannot satisfy the check.
  const fleetReads = calls.filter(path => path === '/api/v1/admin/fleet').length
  await Promise.all([
    page.waitForEvent('framenavigated', frame =>
      frame === page.mainFrame() && frame.url() === origin + '/admin/fleet'),
    page.goBack(),
  ])
  await at('/login')
  assert.equal(await page.getByRole('button', { name: 'Sign out' }).count(), 0)
  assert.equal(calls.filter(path => path === '/api/v1/admin/fleet').length, fleetReads)
  role = 'CUSTOMER'
  exp = Math.floor(Date.now() / 1000) + 3
  await signIn()
  await at('/book')
  await at('/login')
  await page.getByText('Session expired. Sign in again.').waitFor()
  assert.deepEqual(errors, [])
  await page.close()
  console.log(width, 'PASS SPA fallback, history, role isolation, tracking, logout, refresh and expiry')
}

try {
  await Promise.all([320, 390, 768, 1280].map(check))
} catch (error) {
  await captureFailure(browser, import.meta.url).catch(failure => console.warn('Diagnostics unavailable', failure))
  throw error
} finally {
  await browser.close()
  await server.close()
}
