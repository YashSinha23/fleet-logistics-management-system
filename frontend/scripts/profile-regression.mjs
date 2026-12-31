import { captureFailure } from './browser-diagnostics.mjs'
import { locationFixture, quoteFor } from './booking-fixtures.mjs'
import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'
import { preview } from 'vite'

// Local default fixtures. An isolated live run can supply disposable legacy credentials.
const live = Boolean(process.env.FLEET_TEST_EMAIL)
const server = await preview({ preview: { host: '127.0.0.1', port: 0 } })
const origin = 'http://127.0.0.1:' + server.httpServer.address().port
const browser = await chromium.launch({ channel: 'chrome', headless: true })

async function check(width) {
  const mobile = width < 750
  const page = await browser.newPage({ viewport: { width, height: 740 }, isMobile: mobile, hasTouch: mobile })
  page.setDefaultTimeout(10000)
  const errors = []
  const bookings = []
  const patches = []
  const email = process.env.FLEET_TEST_EMAIL || 'customer@example.test'
  let profile = { email, fullName: null, profileComplete: false }
  let fail = true
  const token = 'test.' + Buffer.from('{"role":"CUSTOMER"}').toString('base64url') + '.signature'
  page.on('pageerror', e => errors.push(e.message))
  page.on('request', req => {
    if (req.method() === 'POST' && req.url().endsWith('/orders')) bookings.push(req.postDataJSON())
    if (req.method() === 'PATCH') patches.push(req.postDataJSON())
  })
  await page.route('**/tile/**', route => route.fulfill({ body: Buffer.alloc(0) }))
  if (!live) await page.route('**/api/**', route => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    if (path.endsWith('/login')) return route.fulfill({ json: { accessToken: token } })
    if (req.headers().authorization !== 'Bearer ' + token) return route.fulfill({ status: 401 })
    if (path === '/api/v1/orders/quote') return route.fulfill({ json: quoteFor(route.request().postDataJSON(), profile.fullName) })
    if (path.startsWith('/api/v1/orders/locations/')) return locationFixture(route)
    if (path.endsWith('/auth/me')) {
      if (req.method() === 'PATCH') {
        if (fail) {
          fail = false
          return route.fulfill({ status: 503 })
        }
        profile = { ...profile, ...req.postDataJSON(), profileComplete: true }
      }
      return route.fulfill({ json: profile })
    }
    if (path.endsWith('/orders') && req.method() === 'GET') return route.fulfill({ json: [] })
    if (path.endsWith('/orders') && bookings.length === 1)
      return route.fulfill({ status: 409, json: { code: 'PROFILE_INCOMPLETE' } })
    if (path.endsWith('/orders')) return route.fulfill({ status: 201, json: { id: 'created' } })
    return route.fulfill({ status: 404 })
  })
  const button = name => page.getByRole('button', { name, exact: true })
  const link = name => page.getByRole('link', { name, exact: true }).click()
  const name = page.getByRole('textbox', { name: 'Full name' })
  const dialog = page.getByRole('dialog')
  const book = button('Book delivery')
  const avatar = page.getByLabel('Open account')
  const fits = async () => assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  await page.goto(origin)
  await page.fill('[name=email]', email)
  await page.fill('[name=password]', process.env.FLEET_TEST_PASSWORD || 'TestCustomer123!')
  await button('Sign in').click()
  await page.waitForURL('**/book')
  assert.equal(await dialog.count(), 0)
  await link('My Orders')
  await page.getByText('No deliveries yet.', { exact: false }).waitFor()
  await link('Account')
  await button('Add your full name →').waitFor()
  await link('Book Delivery')
  await button('Shuffle').click()
  if (mobile) await button('Expand delivery details').click()
  await button('Continue').click()
  await dialog.waitFor()
  const bounds = await dialog.boundingBox()
  if (mobile) assert.equal(bounds.y + bounds.height, 740)
  else assert.ok(Math.abs(bounds.x + bounds.width / 2 - width / 2) < 1)
  await fits()
  await button('Not now').click()
  assert.equal(await dialog.count(), 0)
  assert.equal(bookings.length, 0)
  await button('Continue').click()
  await page.keyboard.press('Escape')
  await dialog.waitFor({ state: 'hidden' })
  await button('Continue').click()
  await name.fill('   ')
  assert.ok(await button('Save and continue').isDisabled())
  await name.fill('  María Rivera  ')
  await button('Save and continue').click()
  if (!live) {
    await page.getByRole('alert').waitFor()
    assert.equal(await name.inputValue(), '  María Rivera  ')
    await button('Save and continue').click()
  }
  await page.getByText(/Profile saved/).waitFor()
  assert.equal(await avatar.textContent(), 'MR')
  assert.equal(bookings.length, 0)
  if (mobile) assert.equal(await page.locator('article').getAttribute('data-view'), 'details')
  await link('Account')
  await button('Edit').click()
  assert.ok(await button('Save changes').isDisabled())
  assert.equal(await page.locator('input').count(), 1)
  assert.equal(await name.getAttribute('maxlength'), '150')
  if (mobile) {
    const signOut = await button('Sign out').boundingBox()
    const nav = await page.getByRole('navigation').boundingBox()
    assert.ok(signOut.y + signOut.height <= nav.y)
  }
  await name.fill('Discard this')
  await button('Cancel').click()
  await button('Edit').click()
  assert.equal(await name.inputValue(), 'María Rivera')
  await name.fill('  Jordan Lee  ')
  await button('Save changes').click()
  await page.getByText('Your profile has been updated.').waitFor()
  assert.equal(await avatar.innerText(), 'JL')
  assert.deepEqual(patches.at(-1), { fullName: 'Jordan Lee' })
  await fits()
  await link('Book Delivery')
  if (!live) {
    await button('Review delivery').click()
    await book.click()
    await dialog.waitFor()
    await name.fill('Jordan Lee')
    await button('Save and continue').click()
    await dialog.waitFor({ state: 'hidden' })
    assert.equal(bookings.length, 1)
  }
  await button('Review delivery').click()
  await book.click()
  await page.waitForURL('**/orders/*')
  if (!live) assert.deepEqual(bookings[0], bookings[1])
  else assert.equal(bookings.length, 1)
  await link('Account')
  await button('Sign out').click()
  await page.waitForURL('**/login')
  assert.deepEqual(errors, [])
  console.log(width, live ? 'LIVE' : 'fixture', 'PASS completion, dismissal, draft, editing, initials, booking, logout')
  await page.close()
}

try {
  if (live) await check(390)
  else for (const width of [320, 390, 1280]) await check(width)
} catch (error) {
  await captureFailure(browser, import.meta.url).catch(failure => console.warn('Diagnostics unavailable', failure))
  throw error
} finally {
  await browser.close()
  await server.close()
}
