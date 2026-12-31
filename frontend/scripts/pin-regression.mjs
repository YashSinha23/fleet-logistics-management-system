import { captureFailure } from './browser-diagnostics.mjs'
import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'
import { preview } from 'vite'
import { stops, previewFor, quoteFor } from './booking-fixtures.mjs'

const server = await preview({ preview: { host: '127.0.0.1', port: 0 } })
const origin = 'http://127.0.0.1:' + server.httpServer.address().port
const browser = await chromium.launch({ channel: 'chrome', headless: true })
const token = 'test.' + Buffer.from('{"role":"CUSTOMER"}').toString('base64url') + '.signature'

async function run(width) {
  const mobile = width <= 750
  const page = await browser.newPage({
    viewport: { width, height: width === 320 ? 640 : 844 }, isMobile: mobile, hasTouch: mobile,
  })
  page.setDefaultTimeout(8000)
  const errors = [], previews = [], lookups = []
  let quotes = 0
  let failure = ''
  page.on('pageerror', e => errors.push(e.message))
  await page.route('**/tile/**', r => r.fulfill({ body: Buffer.alloc(0) }))
  await page.route('**/api/**', r => {
    const req = r.request()
    const { pathname, searchParams } = new URL(req.url())
    if (pathname.endsWith('/login')) return r.fulfill({ json: { accessToken: token } })
    if (pathname.endsWith('/me')) return r.fulfill({ json: {
      profileComplete: true, fullName: 'Test Customer', email: 'test@example.test',
    } })
    if (pathname.endsWith('/quote')) {
      quotes++
      if (failure === 'quote') return r.fulfill({ status: 503 })
      return r.fulfill({ json: quoteFor(req.postDataJSON()) })
    }
    if (pathname.endsWith('/shuffle')) return r.fulfill({ json: stops })
    if (pathname.endsWith('/reverse')) {
      const point = { latitude: Number(searchParams.get('latitude')), longitude: Number(searchParams.get('longitude')) }
      lookups.push(point)
      if (failure === 'quota') return r.fulfill({ status: 429 })
      if (failure === 'empty') return r.fulfill({ json: { ...point, address: '' } })
      if (failure === 'duplicate') return r.fulfill({ json: { ...lookups[1], address: 'Moved stop 2' } })
      if (failure === 'address') return r.fulfill({ status: 400 })
      return r.fulfill({ json: { ...point, address: 'Moved stop ' + lookups.length } })
    }
    if (pathname.endsWith('/route-preview')) {
      previews.push(req.postDataJSON())
      if (failure === 'route') return r.fulfill({ status: 422 })
      return r.fulfill({ json: previewFor(previews.at(-1)) })
    }
    errors.push(pathname)
    return r.fulfill({ status: 404 })
  })
  const client = await page.context().newCDPSession(page)
  const touch = (type, ...touchPoints) => client.send('Input.dispatchTouchEvent', { type, touchPoints })
  const button = name => page.getByRole('button', { name, exact: true })
  const pin = key => page.locator('[data-booking-pin="' + key + '"]')
  async function drag(key) {
    await page.waitForTimeout(600)
    const box = await pin(key).boundingBox()
    const x = box.x + box.width / 2, y = box.y + box.height / 2
    const dy = key === 'pickup' ? 64 : -64
    const count = lookups.length
    if (mobile) {
      await touch('touchStart', { x, y })
      for (let i = 1; i <= 8; i++) await touch('touchMove', { x: x + i * 2, y: y + dy * i / 8 })
    } else {
      await page.mouse.move(x, y)
      await page.mouse.down()
      await page.mouse.move(x + 16, y + dy, { steps: 8 })
    }
    assert.equal(lookups.length, count)
    if (mobile) await touch('touchEnd')
    else await page.mouse.up()
    if (failure) {
      const reasons = {
        quote: /Quote unavailable/,
        address: /Select a location in Manhattan/,
        quota: /Wait a moment before moving another pin/,
        empty: /Address lookup unavailable/,
        duplicate: /Choose a different stop/,
        route: /Try a location closer to a road/,
      }
      await page.getByText(reasons[failure]).waitFor()
      assert.deepEqual(await pin(key).boundingBox(), box)
    } else {
      await page.waitForFunction(value => Array.from(document.querySelectorAll('input, strong')).some(i => i.value === value || i.textContent === value), 'Moved stop ' + (count + 1))
      assert.deepEqual(previews.at(-1)[key], lookups.at(-1))
    }
    assert.equal(lookups.length, count + 1)
  }
  await page.goto(origin)
  await page.fill('[name=email]', 'test@example.test')
  await page.fill('[name=password]', 'TestPassword123!')
  await button('Sign in').click()
  await button('Shuffle').click()
  await page.getByText('0.91 mi').waitFor()
  await drag('pickup')
  if (mobile) {
    await page.locator('article[data-view="split"]').waitFor()
    await button('Full map').click()
  }
  await drag('delivery')
  if (mobile) await page.locator('article[data-view="map"]').waitFor()
  assert.equal(previews.length, 3)
  for (failure of ['address', 'quota', 'empty', 'duplicate']) {
    await drag('pickup')
    assert.equal(previews.length, 3)
  }
  failure = 'route'
  await drag('delivery')
  assert.equal(previews.length, 4)
  assert.deepEqual(await page.locator('input[role=combobox]').evaluateAll(inputs => inputs.map(i => i.value)), ['Moved stop 1', 'Moved stop 2'])
  failure = ''
  if (mobile) await button('Show details').click()
  await button('Continue').click()
  await button('Review delivery').click()
  await page.getByText('6–17 min').waitFor()
  if (mobile) {
    await button('Restore split view').click()
    await button('Full map').click()
  }
  failure = 'quote'
  await drag('pickup')
  assert.equal(await page.getByText('Moved stop 1', { exact: true }).count(), 1)
  failure = ''
  await drag('pickup')
  assert.equal(quotes, 3)
  assert.equal(previews.length, 6)
  if (mobile) {
    await page.locator('article[data-view="map"]').waitFor()
    await button('Show details').click()
  }
  await page.getByText('Moved stop ' + lookups.length, { exact: true }).waitFor()
  await button('Book delivery').waitFor()
  assert.deepEqual(errors, [])
  await page.close()
  console.log(width, 'PASS pin moves, sheet state, reverse lookup and route rollback')
}

try {
  await Promise.all([320, 390, 1280].map(run))
} catch (error) {
  await captureFailure(browser, import.meta.url).catch(failure => console.warn('Diagnostics unavailable', failure))
  throw error
} finally {
  await browser.close()
  await server.close()
}
