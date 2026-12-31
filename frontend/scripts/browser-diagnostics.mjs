import { mkdir, writeFile } from 'node:fs/promises'
import { basename, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const directory = fileURLToPath(new URL('../test-results/', import.meta.url))
const journeys = new WeakMap()

export function watchNavigation(page) {
  const steps = []
  journeys.set(page, steps)
  page.on('framenavigated', frame => {
    if (frame !== page.mainFrame()) return
    steps.push({ time: Date.now(), path: new URL(frame.url()).pathname })
    if (steps.length > 30) steps.shift()
  })
}

// Capture before browser teardown. Never include request bodies, tokens or input values.
export async function captureFailure(browser, suite) {
  if (process.env.FLEET_TEST_EMAIL) return
  const name = basename(fileURLToPath(suite), '.mjs')
  await mkdir(directory, { recursive: true })
  const pages = browser.contexts().flatMap(context => context.pages())
  await Promise.all(pages.map(async (page, index) => {
    const viewport = page.viewportSize()
    const path = join(directory, [name, viewport?.width, index].join('-'))
    const state = await page.evaluate(() => ({
      path: location.pathname,
      historyLength: history.length,
      ready: document.readyState,
      fonts: document.fonts.status,
      width: innerWidth,
      scrollWidth: document.documentElement.scrollWidth,
      inputs: Array.from(document.querySelectorAll('form input'), el => ({
        name: el.name, fontSize: getComputedStyle(el).fontSize,
      })),
    })).catch(() => null)
    const report = { viewport, state, navigation: journeys.get(page) }
    console.error('Browser diagnostic', path, state?.path, viewport)
    await writeFile(path + '.json', JSON.stringify(report, null, 2))
    await page.screenshot({
      path: path + '.png', timeout: 4000, mask: [page.locator('input, textarea')],
    }).catch(error => console.warn('Screenshot unavailable', error.message))
  }))
}
