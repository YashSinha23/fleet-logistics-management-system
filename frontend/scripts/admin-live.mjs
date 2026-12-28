import { chromium } from 'playwright-core'
import assert from 'node:assert/strict'
import { fileURLToPath } from 'node:url'

// Called by the disposable -CheckAdmin fixture. Never use personal credentials.
let input = ''
for await (const chunk of process.stdin) input += chunk
const { email, password } = JSON.parse(input)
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
  assert.equal(await page.getByText('Stale GPS', { exact: true }).count(), 2)
  assert.equal(await page.getByText('Fresh GPS', { exact: true }).count(), 96)
  const refresh = await page.waitForResponse('**/api/v1/admin/fleet', { timeout: 6000 })
  assert.equal(refresh.status(), 200)
  await page.getByRole('button', { name: 'Sign out' }).click()
  await page.getByText('Track a delivery').waitFor()
  assert.deepEqual(errors, [])
  console.log('PASS: signed admin login, 100 drivers, GPS labels, refresh and sign-out')
} finally {
  await browser.close()
}
