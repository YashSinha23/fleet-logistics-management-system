import { chromium } from 'playwright-core'
import assert from 'node:assert/strict'
import { fileURLToPath } from 'node:url'

const dist = fileURLToPath(new URL('../dist', import.meta.url))
const browser = await chromium.launch({ channel: 'chrome', headless: true, args: ['--disable-gpu'] })
const token = 'test.' + Buffer.from(JSON.stringify({ role: 'ADMIN' })).toString('base64url') + '.signature'
const assignment = { orderId: '12345678-abcd', assignmentId: 'work-1' }
const point = (latitude, longitude) => ({ latitude, longitude })
const a = point(40.75, -73.985), b = point(40.753, -73.982), c = point(40.756, -73.98)
const trip = {
  driverId: 'alpha', assignment, routeStatus: 'READY',
  stops: { pickup: { ...b, address: 'Midtown' }, delivery: { ...c, address: 'Grand Central' } },
  route: { toPickup: [a,b], toDelivery: [b,c], roadMeters: 1200 },
}

async function run(width) {
  const page = await browser.newPage({ viewport: { width, height: 850 }, reducedMotion: 'reduce' })
  page.setDefaultTimeout(8000)
  const errors = []
  let active = true, stale = false, delayed = false, moved = false, pending
  const gate = new Promise(resolve => { pending = resolve })
  page.on('pageerror', e => errors.push(e.message))
  await page.route('**/*', async route => {
    const path = new URL(route.request().url()).pathname
    const reply = json => route.fulfill({ json })
    if (path.startsWith('/tile/')) return route.fulfill({ body: Buffer.alloc(0) })
    if (!path.startsWith('/api/')) return route.fulfill({ path: dist + (path === '/' ? '/index.html' : path) })
    if (path.endsWith('/login')) return reply({ accessToken: token })
    const drivers = [
      { driverId: 'alpha', displayName: 'Anna', activity: active ? 'ASSIGNED' : 'WAITING',
        gpsHealth: stale ? 'STALE' : 'FRESH', position: { ...(moved ? b : a), recordedAt: new Date().toISOString() } },
      { driverId: 'beta', displayName: 'Ben', activity: 'WAITING', gpsHealth: 'FRESH',
        position: { ...c, recordedAt: new Date().toISOString() } },
    ]
    if (path.endsWith('/fleet')) return reply({ drivers, asOf: new Date().toISOString(), totalDrivers: 2,
      byActivity: { ASSIGNED: +active, WAITING: active ? 1 : 2 }, byGpsHealth: { FRESH: stale ? 1 : 2, STALE: +stale } })
    if (path.endsWith('/alpha/trip')) {
      if (delayed) await gate
      return reply(trip)
    }
    const driver = drivers.find(d => path.endsWith('/' + d.driverId))
    if (!driver) { errors.push(path); return route.fulfill({ status: 404 }) }
    const busy = active && driver.driverId === 'alpha'
    return reply({ driver, available: !busy, assignment: busy ? assignment : null, registrationCode: 'NY-' + driver.driverId })
  })
  const button = name => page.getByRole('button', { name })
  const see = text => page.getByText(text, { exact: true }).waitFor()
  const pin = name => page.locator('.leaflet-marker-icon[title^="' + name + '"]')
  await page.goto('http://127.0.0.1:14787/')
  await page.fill('[name=email]', 'admin@example.test')
  await page.fill('[name=password]', 'Examplepass123!')
  await button('Sign in').click()
  const search = page.getByLabel('Search drivers')
  await search.fill('ALPH')
  await pin('Ben').waitFor({ state: 'detached' })
  await page.getByLabel('Filter activity').selectOption('WAITING')
  await see('No matching drivers.')
  await page.getByLabel('Filter activity').selectOption('ASSIGNED')
  await page.locator('aside li button').click()
  await see('Grand Central')
  await button('Show route').click()
  await pin('Pickup').waitFor()
  await pin('Delivery').waitFor()
  await button('Hide route').click()
  await pin('Delivery').waitFor({ state: 'detached' })
  await button('Show route').click()
  await pin('Delivery').waitFor()
  await button('Follow driver').click()
  moved = true
  await page.waitForTimeout(2800)
  const marker = await pin('Anna').boundingBox()
  const map = await page.getByLabel('Manhattan fleet map').boundingBox()
  assert(Math.abs(marker.x + marker.width / 2 - map.x - map.width / 2) < 4)
  assert(Math.abs(marker.y + marker.height / 2 - map.y - map.height / 2) < 4)
  assert(map.y >= -1 && map.y + map.height <= 851, 'Follow should bring the map into view')
  await page.mouse.move(map.x + 45, map.y + 100)
  await page.mouse.down()
  await page.mouse.move(map.x + 85, map.y + 135, { steps: 4 })
  await page.mouse.up()
  await button('Follow driver').click()
  stale = true
  await page.locator('.leaflet-marker-icon[data-state="STALE"]').waitFor()
  assert(await button('Follow driver').isDisabled())
  active = false
  await see('No active delivery.')
  await pin('Pickup').waitFor({ state: 'detached' })
  await button('Back to fleet').click()
  await see('No matching drivers.')
  await search.fill('')
  await page.getByLabel('Filter activity').selectOption('')
  active = true
  stale = false
  delayed = true
  const request = page.waitForRequest('**/alpha/trip')
  await pin('Anna').click()
  await request
  await pin('Ben').click()
  pending()
  await see('NY-beta')
  await see('No active delivery.')
  assert.equal(await page.getByText('Grand Central').count(), 0)
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true)
  await button('Sign out').click()
  await see('Track a delivery')
  assert.deepEqual(errors, [])
  await page.close()
  console.log(width, 'PASS filters, selection, route, follow, stale GPS, release and late reply')
}

try {
  await Promise.all([320, 390, 768, 1440].map(run))
} finally {
  await browser.close()
}
