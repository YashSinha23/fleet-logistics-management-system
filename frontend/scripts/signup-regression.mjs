import { checkHeader } from './check-header.mjs'
import { chromium } from 'playwright-core'
import assert from 'node:assert/strict'
import { fileURLToPath } from 'node:url'

const dist = fileURLToPath(new URL('../dist', import.meta.url))
const token = 'test.' + Buffer.from('{"role":"CUSTOMER"}').toString('base64url') + '.signature'
const browser = await chromium.launch({ channel: 'chrome', headless: true })
try {
  for (const width of [320, 390, 750, 751, 1280]) {
    const mobile = width <= 750
    const page = await browser.newPage({
      viewport: { width, height: mobile ? 700 : 850 }, isMobile: mobile, hasTouch: mobile,
    })
    const fits = async () => {
      const form = await page.locator('form').boundingBox()
      const map = await page.getByLabel('Manhattan delivery route').boundingBox()
      assert.ok(form.x >= 0 && form.x + form.width <= width)
      assert.ok(mobile ? form.y >= map.y + map.height : form.x + form.width <= map.x)
      assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
      if (mobile) assert.ok(await page.locator('form input').evaluateAll(inputs =>
        inputs.every(input => parseFloat(getComputedStyle(input).fontSize) >= 16)))
    }
    let loginAttempts = 0
    page.setDefaultTimeout(6500)
    const calls = [], errors = []
    page.on('pageerror', e => errors.push(e.message))
    await page.route('**/*', route => {
      const req = route.request()
      const path = new URL(req.url()).pathname
      if (path.startsWith('/tile/')) return route.fulfill({ body: Buffer.alloc(0) })
      if (!path.startsWith('/api/'))
        return route.fulfill({ path: dist + (path === '/' ? '/index.html' : path) })
      calls.push(req)
      if (path.endsWith('/login')) {
        loginAttempts++
        return loginAttempts === 1 ? route.fulfill({ status: 401 }) : route.fulfill({ json: { accessToken: token } })
      }
      if (path.endsWith('/register'))
        return route.fulfill({ status: calls.length === 1 ? 409 : 201, json: { accessToken: token } })
      return route.fulfill({ json: { fullName: 'María Rivera', email: 'retry@example.test' } })
    })
    await page.goto('http://127.0.0.1:14787/')
    const click = name => page.getByRole('button', { name, exact: true }).click()
    const fill = (name, value) => page.fill('[name=' + name + ']', value)
    assert.equal(await page.locator('[name=fullName]').count(), 0)
    await fits()
    await checkHeader(page)
    await click('Create a customer account')
    await fits()
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
    await fill('fullName', '   ')
    await fill('email', 'signup@example.test')
    await fill('password', 'TestPassword123!')
    await click('Show password')
    assert.equal(await page.locator('[name=password]').getAttribute('type'), 'text')
    await click('Hide password')
    await click('Create account')
    await fill('fullName', '  María Rivera  ')
    await fill('password', 'short')
    await click('Create account')
    await fill('password', '李'.repeat(25))
    await click('Create account')
    assert.equal(calls.length, 0)
    await fill('password', 'TestPassword123!')
    await click('Create account')
    await page.getByText('That email is already registered.').waitFor()
    await fits()
    await fill('email', 'retry@example.test')
    const profile = page.waitForRequest('**/api/v1/auth/me')
    await click('Create account')
    assert.equal((await profile).headers().authorization, 'Bearer ' + token)
    assert.deepEqual(calls[1].postDataJSON(), {
      fullName: 'María Rivera', email: 'retry@example.test', password: 'TestPassword123!',
    })
    assert.equal(calls.filter(r => r.url().includes('/auth/') && r.method() === 'POST').length, 2)
    assert.equal(calls.filter(r => r.url().endsWith('/register')).length, 2)
    await page.getByRole('link', { name: 'Account', exact: true }).click()
    await click('Sign out')
    await page.getByRole('button', { name: 'Sign in', exact: true }).waitFor()
    await fits()
    assert.equal(await page.locator('[name=fullName]').count(), 0)
    const password = page.locator('[name=password]')
    assert.equal(await password.getAttribute('autocomplete'), 'current-password')
    await fill('email', 'invalid')
    await fill('password', 'IncorrectPassword!')
    await click('Sign in')
    assert.equal(loginAttempts, 0)
    await fill('email', 'retry@example.test')
    await click('Sign in')
    await page.getByText('Check your email and password.').waitFor()
    await fits()
    await fill('password', 'TestPassword123!')
    await click('Sign in')
    await page.waitForURL('**/book')
    assert.equal(loginAttempts, 2)
    const login = calls.filter(req => req.url().endsWith('/login')).at(-1)
    assert.equal(login.headers().authorization, undefined)
    assert.deepEqual(login.postDataJSON(), { email: 'retry@example.test', password: 'TestPassword123!' })
    assert.deepEqual(errors, [])
    await page.close()
    console.log('Signup and login passed at', width)
  }
} finally {
  await browser.close()
}
