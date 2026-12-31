import { captureFailure } from './browser-diagnostics.mjs'
import { locationFixture, quoteFor } from './booking-fixtures.mjs'
import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'
import { fileURLToPath } from 'node:url'

const dist = fileURLToPath(new URL('../dist', import.meta.url))
const token = 'test.' + Buffer.from('{"role":"CUSTOMER"}').toString('base64url') + '.signature'
const browser = await chromium.launch({ channel: 'chrome', headless: true })
const pickup = { latitude: 40.758, longitude: -73.98, address: 'Midtown '.repeat(30) }
const delivery = { latitude: 40.7484, longitude: -73.9857, address: 'Empire State Building '.repeat(20) }
const position = { latitude: 40.752, longitude: -73.972 }
const order = { id: 'trip', pickup, delivery, status: 'ASSIGNED' }
const trip = { position, toPickup: [position, pickup], toDelivery: [pickup, delivery],
  progress: 0, roadMeters: 1500, observedAt: new Date().toISOString() }

async function run(width, height, reducedMotion) {
  const page = await browser.newPage({ viewport: { width, height }, hasTouch: true, isMobile: true, reducedMotion })
  page.setDefaultTimeout(8000)
  const errors = []
  page.on('pageerror', e => errors.push(e.stack))
  await page.route('**/*', route => {
    const path = new URL(route.request().url()).pathname
    if (path.startsWith('/tile/')) return route.fulfill({ body: Buffer.alloc(0) })
    if (!path.startsWith('/api/')) return route.fulfill({ path: dist + (path === '/' ? '/index.html' : path) })
    if (path === '/api/v1/orders/quote') return route.fulfill({ json: quoteFor(route.request().postDataJSON(), 'Test Customer') })
    if (path.startsWith('/api/v1/orders/locations/')) return locationFixture(route)
    if (path.endsWith('/login')) return route.fulfill({ json: { accessToken: token } })
    if (path.endsWith('/me')) return route.fulfill({ json: { fullName: 'Test Customer', profileComplete: true } })
    if (path.endsWith('/orders')) return route.fulfill({ json: [order] })
    if (path.endsWith('/tracking/trip')) return route.fulfill({ json: { order, trip } })
    errors.push(path)
    return route.fulfill({ status: 404 })
  })
  const client = await page.context().newCDPSession(page)
  const card = page.locator('aside')
  const map = page.getByLabel('Manhattan delivery route')
  const nav = page.getByRole('navigation', { includeHidden: true })
  const body = card.locator('> div').last()
  const top = card.locator('> div').first()
  const splitHeight = (height - 55 - 68) / 2
  async function swipe(y, dy, slow = false) {
    const send = (type, value) => client.send('Input.dispatchTouchEvent', {
      type, touchPoints: value == null ? [] : [{ x: 120, y: value }],
    })
    await send('touchStart', y)
    if (slow) await page.waitForTimeout(550)
    for (let i = 1; i <= 6; i++) {
      await page.waitForTimeout(22)
      await send('touchMove', y + dy * i / 6)
    }
    await send('touchEnd')
  }
  async function check(view) {
    await page.locator('article[data-view="' + view + '"]').waitFor()
    await page.locator('article').evaluate(async el => {
      await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))
      await Promise.allSettled(el.getAnimations({ subtree: true })
        .filter(a => a instanceof CSSTransition).map(a => a.finished))
    })
    await page.waitForTimeout(400)
    assert.equal(await page.locator('article').getAttribute('data-view'), view)
    assert.equal(await page.evaluate(() => scrollY), 0)
    assert.equal(await nav.isVisible(), view !== 'map')
    assert.equal(await card.isVisible(), view !== 'map')
    assert.equal(await map.isVisible(), view !== 'details')
    if (view !== 'details') assert.equal((await map.boundingBox()).height, view === 'map' ? height : splitHeight)
    if (view !== 'map') assert.equal((await card.boundingBox()).height, view === 'details' ? height - 68 : splitHeight)
  }
  const click = name => page.getByRole('button', { name, exact: true }).click()
  await page.goto('http://127.0.0.1:14787/')
  await page.fill('[name=email]', 'customer@example.test')
  await page.fill('[name=password]', 'Examplepass123!')
  await click('Sign in')
  await map.waitFor()
  await click('Shuffle')
  await page.getByText('0.91 mi').waitFor()
  await check('split')
  await swipe(135, 90, true)
  await check('split')
  await swipe(140, 100)
  await check('map')
  const pinch = (type, distance) => client.send('Input.dispatchTouchEvent', {
    type, touchPoints: distance ? [
      { id: 1, x: 150 - distance, y: 200 }, { id: 2, x: 150 + distance, y: 200 },
    ] : [],
  })
  const zoom = async () => (await page.locator('[title="Delivery"]').boundingBox()).y
  const beforePinch = await zoom()
  await pinch('touchStart', 40)
  await pinch('touchMove', 65)
  await page.waitForTimeout(80)
  await pinch('touchMove', 80)
  await pinch('touchEnd')
  await check('map')
  assert.ok(Math.abs(await zoom() - beforePinch) > 5)
  await page.touchscreen.tap(40, 120)
  await check('map')
  await swipe(200, -100)
  await check('split')
  for (const title of ['Pickup', 'Delivery']) {
    await swipe(55 + splitHeight + 12, 100)
    await check('map')
    await page.locator('[title="' + title + '"]').tap()
    await check('split')
  }
  await swipe(55 + splitHeight + 12, -110)
  await check('details')
  await swipe(180, -90)
  await check('details')
  await swipe(32, 110)
  await check('split')
  await click('Continue')
  await check('details')
  const pickupUnit = page.getByLabel('Pickup unit')
  await pickupUnit.fill('4B')
  await pickupUnit.blur()
  const scroller = card.locator('fieldset').first().locator('../..')
  await swipe(height - 200, -135)
  await check('details')
  assert.ok(await scroller.evaluate(node => node.scrollTop > 0))
  await swipe(32, 110)
  await check('split')
  await swipe(140, 100)
  await check('map')
  await page.locator('[title="Delivery"]').tap()
  await check('split')
  assert.equal(await pickupUnit.inputValue(), '4B')
  await swipe(55 + splitHeight + 12, -110)
  await check('details')
  await click('Review delivery')
  await page.getByText('6–17 min').waitFor()
  await check('details')
  const reviewBody = card.locator('div').filter({ has: page.getByText('Price breakdown') })
  const scrollTop = () => reviewBody.first().evaluate(el => el.scrollTop)
  await swipe(height - 180, -150)
  await check('details')
  assert.ok(await scrollTop() > 0)
  await swipe(30, 110)
  await check('split')
  await swipe(140, 100)
  await check('map')
  await page.locator('[title="Pickup"]').tap()
  await check('split')
  await page.getByText('6–17 min').waitFor()
  await swipe(55 + splitHeight + 12, -110)
  await check('details')
  await click('Back to details')
  await check('details')
  assert.equal(await pickupUnit.inputValue(), '4B')
  await click('Back to locations')
  await check('split')
  await page.getByRole('link', { name: 'My Orders', exact: true }).tap()
  await page.locator('a[href="/orders/trip"]').click()
  const driver = page.locator('[title="Simulated driver"]')
  await driver.waitFor()
  assert.equal(await page.locator('[data-booking-pin]').count(), 0)
  await check('split')
  await swipe(height - 120, -110)
  await check('split')
  assert.ok(await body.evaluate(el => el.scrollTop > 0))
  await swipe(55 + splitHeight + 12, -120)
  await check('details')
  const header = await top.boundingBox()
  await body.evaluate(el => { el.scrollTop = 0 })
  await swipe(160, 100)
  await check('details')
  await swipe(360, -140)
  await check('details')
  assert.ok(await body.evaluate(el => el.scrollTop > 0))
  assert.deepEqual(await top.boundingBox(), header)
  await body.evaluate(el => { el.scrollTop = el.scrollHeight })
  await swipe(340, -110)
  await check('details')
  await click('Restore split view')
  await check('split')
  await click('Full map')
  await check('map')
  await driver.tap()
  await check('split')
  await click('Full map')
  await check('map')
  await click('Show details')
  await check('split')
  assert.deepEqual(errors, [])
  console.log(width, 'PASS map, stops, assigned driver, native scroll, header, navigation and buttons')
  await page.close()
}
try {
  await run(390, 740, 'no-preference')
  await run(320, 640, 'reduce')
} catch (error) {
  await captureFailure(browser, import.meta.url).catch(failure => console.warn('Diagnostics unavailable', failure))
  throw error
} finally {
  await browser.close()
}
