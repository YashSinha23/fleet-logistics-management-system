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
    if (path.endsWith('/login')) {
      const claims = Buffer.from(JSON.stringify({ role, exp })).toString('base64url')
      return route.fulfill({ json: { accessToken: 'test.' + claims + '.signature' } })
    }
    if (path === '/api/v1/orders') return route.fulfill({ json: orders })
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
  const at = path => page.waitForURL(origin + path)
  const click = name => page.getByRole('button', { name, exact: true }).click()
  // Exercise protected destinations before the navigation links arrive in 7.7.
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
  await page.selectOption('select', 'two')
  await at('/orders/two')
  await page.goBack()
  await at('/book')
  await page.waitForFunction(() => document.querySelector('select')?.value === 'one')
  await page.goForward()
  await at('/orders/two')
  await page.waitForFunction(() => document.querySelector('select')?.value === 'two')
  await visit('/orders/missing')
  await page.getByText('Tracking unavailable').waitFor()
  await visit('/orders')
  await at('/orders')
  for (const path of ['/home', '/admin/fleet', '/unknown', '/account', '/login']) {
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
  await visit('/orders')
  await at('/admin/fleet')
  await click('Sign out')
  await at('/login')
  await page.goBack()
  await at('/login')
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
  await Promise.all([360, 1280].map(check))
} finally {
  await browser.close()
  await server.close()
}
