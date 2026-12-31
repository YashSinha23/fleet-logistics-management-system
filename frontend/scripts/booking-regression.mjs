import { captureFailure } from './browser-diagnostics.mjs'
import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'
import { preview } from 'vite'
import { stops, previewFor, quoteFor } from './booking-fixtures.mjs'

const server = await preview({ preview: { host: '127.0.0.1', port: 0 } })
const origin = 'http://127.0.0.1:' + server.httpServer.address().port
const browser = await chromium.launch({ channel: 'chrome', headless: true })
const token = 'test.' + Buffer.from('{"role":"CUSTOMER"}').toString('base64url') + '.signature'

async function checkReviewLayout(page, mobile) {
  const panel = page.locator('aside')
  const body = panel.locator('[data-sheet-footer]').locator('xpath=preceding-sibling::div[1]')
  const total = page.locator('#booking-total')
  const footer = panel.locator('[data-sheet-footer]')
  const before = await total.boundingBox()
  const bounds = await footer.boundingBox()
  const limit = mobile ? (await page.locator('nav').boundingBox()).y : page.viewportSize().height
  assert.ok(bounds.y + bounds.height <= limit + 1, JSON.stringify({ bounds, limit }))
  assert.ok(await body.evaluate(el => {
    el.scrollTop = el.scrollHeight
    return el.clientHeight >= 32 && el.scrollWidth <= el.clientWidth && el.scrollTop > 0
  }))
  assert.deepEqual(await total.boundingBox(), before)
  assert.equal(await page.evaluate(() => scrollY), 0)
}

async function run(width) {
  const mobile = width <= 750
  const page = await browser.newPage({
    viewport: { width, height: width === 320 ? 640 : 844 }, isMobile: mobile, hasTouch: mobile,
  })
  page.setDefaultTimeout(8000)
  const errors = [], searches = [], previews = [], bookings = []
  let holdPreview = false, held, refreshed = false
  const failures = [503, 422, 200]
  let holdQuote, pendingOrder
  const staleQuote = new Promise(resolve => { holdQuote = resolve })
  const quotes = []
  let failShuffle = true
  page.on('pageerror', e => errors.push(e.message))
  await page.route('**/tile/**', route => route.fulfill({ body: Buffer.alloc(0) }))
  await page.route('**/api/**', route => {
    const req = route.request()
    const { pathname, searchParams } = new URL(req.url())
    if (pathname.endsWith('/login')) return route.fulfill({ json: { accessToken: token } })
    if (req.headers().authorization !== 'Bearer ' + token) return route.fulfill({ status: 401 })
    if (pathname.endsWith('/me')) return route.fulfill({ json: {
      profileComplete: true, fullName: 'María Rivera', email: 'test@example.test',
    } })
    if (pathname.endsWith('/autocomplete')) {
      const text = searchParams.get('text')
      searches.push(text)
      return route.fulfill({ json: text === 'missing' ? [] : [text === '350 Fifth' ? stops.delivery : stops.pickup] })
    }
    if (pathname.endsWith('/route-preview')) {
      previews.push(req.postDataJSON())
      if (holdPreview) {
        held = route
        return
      }
      if (refreshed) return route.fulfill({ json: {
        ...previewFor(req.postDataJSON()), distanceMeters: 2140, durationSeconds: 420,
      } })
      if (failures.length) {
        const status = failures.shift()
        if (status === 200) return route.fulfill({ json: { ...previewFor(req.postDataJSON()), geometry: null } })
        return route.fulfill({ status })
      }
      return route.fulfill({ json: previewFor(req.postDataJSON()) })
    }
    if (pathname.endsWith('/quote')) {
      assert.equal(req.method(), 'POST')
      quotes.push(req.postDataJSON())
      if (quotes.length === 4) { holdQuote(route); return }
      if (quotes.length === 1) return route.fulfill({ status: 503 })
      const data = quoteFor(req.postDataJSON(), 'Verified Sender')
      data.distanceMeters = 2140
      data.eta = { minimumSeconds: 570, maximumSeconds: 1200 }
      data.pricing = { ...data.pricing, distanceFeeCents: 266, totalCents: 766 }
      return route.fulfill({ json: data })
    }
    if (pathname.endsWith('/shuffle')) {
      if (failShuffle) {
        failShuffle = false
        return route.fulfill({ status: 503 })
      }
      return route.fulfill({ json: stops })
    }
    if (pathname.endsWith('/orders') && req.method() === 'POST') {
      bookings.push(req.postDataJSON())
      if (bookings.length === 1) return route.fulfill({ status: 503 })
      pendingOrder = route
      return
    }
    if (pathname.endsWith('/orders') && req.method() === 'GET') return route.fulfill({ json: [] })
    if (pathname.endsWith('/tracking/new')) return route.fulfill({ json: {
      order: { ...stops, id: 'new', status: 'DELIVERED' },
    } })
    errors.push(pathname)
    return route.fulfill({ status: 404 })
  })

  const button = name => page.getByRole('button', { name, exact: true })
  const pickup = page.getByRole('combobox', { name: 'Pickup' })
  const delivery = page.getByRole('combobox', { name: 'Drop-off' })
  const link = name => page.getByRole('link', { name, exact: true }).click()
  const mapPins = page.locator('.leaflet-marker-icon')
  const book = button('Book delivery')
  const ready = () => page.getByText('0.91 mi').waitFor()
  await page.goto(origin)
  await page.fill('[name=email]', 'test@example.test')
  await page.fill('[name=password]', 'TestPassword123!')
  await button('Sign in').click()
  await pickup.waitFor()
  assert.equal(await pickup.inputValue(), '')
  assert.equal(await mapPins.count(), 0)
  assert.ok(await button('Continue').isDisabled())
  await pickup.fill('ab')
  await page.waitForTimeout(510)
  assert.equal(searches.length, 0)
  if (mobile) await page.locator('article[data-view="details"]').waitFor()
  await pickup.fill('missing')
  await page.getByText('No matches in Manhattan.').waitFor()
  await pickup.fill('Midtown')
  const option = page.getByRole('option')
  await option.waitFor()
  if (mobile) await option.tap()
  else {
    await pickup.press('ArrowDown')
    await pickup.press('Enter')
  }
  assert.equal(await pickup.inputValue(), stops.pickup.address)
  assert.ok(await delivery.evaluate(input => input === document.activeElement))
  await page.locator('[title="Pickup"]').waitFor({ state: 'attached' })
  await delivery.fill('350 Fifth')
  await option.click()
  for (const reason of [/Route preview is unavailable/, /No driving route found/, /Route preview is unavailable/]) {
    await page.getByText(reason).waitFor()
    assert.ok(await button('Continue').isDisabled())
    assert.equal(await page.locator('.leaflet-overlay-pane path').count(), 0)
    assert.equal(await mapPins.count(), 2)
    assert.equal(bookings.length, 0)
    await button('Retry').click()
  }
  await ready()
  if (mobile) await page.locator('article[data-view="split"]').waitFor()
  assert.equal(await mapPins.count(), 2)
  assert.equal(await page.locator('.leaflet-overlay-pane path').count(), 2)
  assert.deepEqual(searches, ['missing', 'Midtown', '350 Fifth'])
  assert.deepEqual(previews[0].pickup, { latitude: 40.758, longitude: -73.98 })
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  await button('Swap locations').click()
  await page.waitForFunction(() => document.querySelector('input').value === 'Empire State Building')
  await ready()
  assert.deepEqual(previews.at(-1).delivery, previews[0].pickup)
  await button('Shuffle').click()
  await page.getByText(/Couldn’t shuffle/).waitFor()
  assert.equal(await delivery.inputValue(), stops.pickup.address)
  await button('Clear Pickup').click()
  assert.ok(await button('Continue').isDisabled())
  assert.equal(await page.locator('.leaflet-overlay-pane path').count(), 0)
  await button('Shuffle').click()
  await ready()
  await link('Account')
  await link('Book Delivery')
  await ready()
  assert.equal(await pickup.inputValue(), stops.pickup.address)
  assert.equal(bookings.length, 0)
  // Swap back before the reverse-direction preview arrives. The same stop objects
  // must still get a fresh route, and the late response must never enable booking.
  const swap = button('Swap locations')
  const line = page.locator('.leaflet-overlay-pane path')
  const before = previews.length
  holdPreview = true
  const requested = () => page.waitForRequest(r => r.url().endsWith('/route-preview'))
  await Promise.all([requested(), swap.click()])
  await page.getByText('Calculating route…').waitFor()
  assert.equal(await line.count(), 0)
  assert.ok(await page.getByText('Calculating route…').isDisabled())
  holdPreview = false
  refreshed = true
  await swap.click()
  await page.getByText('1.33 mi').waitFor()
  await held.fulfill({ json: previewFor(previews[before]) })
  await page.getByText('~7 min').waitFor()
  assert.equal(previews.length, before + 2)
  assert.deepEqual(previews.at(-1), previews[0])
  assert.equal(await line.count(), 2)
  assert.equal(await pickup.inputValue(), stops.pickup.address)
  assert.equal(await delivery.inputValue(), stops.delivery.address)
  const count = previews.length
  await button('Continue').click()
  if (mobile) await page.locator('article[data-view="details"]').waitFor()
  const radio = name => page.getByRole('radio', { name })
  assert.ok(await radio('Myself').isChecked())
  await page.getByText('Someone else').click()
  await button('Review delivery').click()
  assert.equal(quotes.length, 0)
  await page.getByText('Enter the recipient’s full name.').waitFor()
  assert.equal(bookings.length, 0)
  const name = page.getByRole('textbox', { name: /Recipient/ })
  await name.fill(' Sam Lee ')
  await page.getByText('Myself').click()
  await page.getByText('Someone else').click()
  assert.equal(await name.inputValue(), ' Sam Lee ')
  await page.getByLabel('Pickup unit').fill(' 4B ')
  await page.getByLabel('Delivery instructions').fill('Ring once')
  await button('Back to locations').click()
  assert.equal(previews.length, count)
  await swap.click()
  await button('Continue').click()
  assert.equal(await page.getByLabel('Delivery unit').inputValue(), ' 4B ')
  await button('Back to locations').click()
  await swap.click()
  await button('Continue').click()
  await link('Account')
  await link('Book Delivery')
  assert.equal(await name.inputValue(), ' Sam Lee ')
  assert.equal(await page.getByLabel('Delivery instructions').inputValue(), 'Ring once')
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  const expected = {
    pickup: { ...stops.pickup, unit: '4B' },
    delivery: { ...stops.delivery, instructions: 'Ring once' },
    recipient: { type: 'OTHER', fullName: 'Sam Lee' },
  }
  const review = button('Review delivery')
  await review.click()
  await page.getByText(/Couldn’t calculate your quote/).waitFor()
  assert.equal(await book.count(), 0)
  assert.equal(await name.inputValue(), ' Sam Lee ')
  await button('Retry quote').click()
  await page.getByText('10–20 min').waitFor()
  await page.getByText('$7.66', { exact: true }).waitFor()
  await book.waitFor()
  assert.equal(await page.locator('#booking-total').innerText(), 'Total $7.66')
  await page.getByText('Verified Sender').waitFor()
  await page.getByText('Sam Lee', { exact: true }).waitFor()
  await page.getByText('Ring once').waitFor()
  assert.deepEqual(quotes, [expected, expected])
  assert.equal(bookings.length, 0)
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
  await button('Edit locations').click()
  assert.equal(await pickup.inputValue(), stops.pickup.address)
  await button('Continue').click()
  await review.click()
  await button('Edit delivery details').click()
  await page.getByLabel('Delivery instructions').fill('Use side door')
  expected.delivery.instructions = 'Use side door'
  await review.click()
  await page.getByText(/Calculating quote/).waitFor()
  const delayed = await Promise.race([staleQuote, page.waitForTimeout(3000)])
  assert.ok(delayed)
  const notes = 'Use front door' + 'x'.repeat(486)
  await page.getByLabel('Delivery instructions').fill(notes)
  expected.delivery.instructions = notes
  await review.click()
  await page.getByText(notes).waitFor()
  await page.waitForTimeout(350)
  await checkReviewLayout(page, mobile)
  if (width === 390) {
    await button('Restore split view').click()
    await page.setViewportSize({ width: 667, height: 375 })
    await page.waitForTimeout(350)
    await checkReviewLayout(page, true)
    await page.setViewportSize({ width: 844, height: 390 })
    await page.waitForTimeout(350)
    await checkReviewLayout(page, false)
    await page.setViewportSize({ width, height: 844 })
    await button('Expand delivery details').click()
    await page.waitForTimeout(350)
    await checkReviewLayout(page, true)
  }
  await delayed.fulfill({ json: quoteFor(quotes[3]) })
  assert.deepEqual(quotes.at(-1), expected)
  assert.equal(bookings.length, 0)
  await book.click()
  await page.getByText(/Booking failed. Check My Orders/).waitFor()
  assert.deepEqual(bookings, [expected])
  await page.getByText('4B', { exact: true }).waitFor()
  assert.equal(await line.count(), 2)
  await book.click()
  await button('Booking delivery\u2026').waitFor()
  await link('My Orders')
  await link('Book Delivery')
  assert.ok(await button('Booking delivery\u2026').isDisabled())
  assert.equal(bookings.length, 2)
  await pendingOrder.fulfill({ status: 201, json: { id: 'new' } })
  await page.waitForURL('**/orders/new')
  assert.deepEqual(bookings, [expected, expected])
  await link('Book Delivery')
  assert.equal(await pickup.inputValue(), '')
  assert.deepEqual(errors, [])
  console.log(width, 'PASS search, mobile sheet, preview, retry, swap, late preview, clear, Shuffle, draft, malformed route and booking recovery')
  await page.close()
}

try {
  await Promise.all([320, 390, 430, 750, 751, 768, 1280, 1440].map(run))
} catch (error) {
  await captureFailure(browser, import.meta.url).catch(failure => console.warn('Diagnostics unavailable', failure))
  throw error
} finally {
  await browser.close()
  await server.close()
}
