import assert from 'node:assert/strict'

export async function checkHeader(page) {
  const size = page.viewportSize()
  if (size.width > 750) return
  // Start below the interactive login map so the swipe scrolls the document.
  const height = await page.locator('form').count() ? 520 : 380
  await page.setViewportSize({ width: size.width, height })
  const header = page.locator('main header').first()
  const session = await page.context().newCDPSession(page)
  const touch = (type, y) => session.send('Input.dispatchTouchEvent', {
    type, touchPoints: y ? [{ x: 14, y }] : [],
  })
  await touch('touchStart', height - 40)
  for (const offset of [70, 100, 130, 160, 190]) await touch('touchMove', height - offset)
  await page.waitForTimeout(150)
  await touch('touchEnd')
  await session.detach()
  await page.waitForFunction(() => scrollY > 0, null, { timeout: 3000 })
  assert.equal((await header.boundingBox()).y, 0)
  await page.evaluate(() => window.scrollTo(0, 0))
  await page.setViewportSize(size)
}
