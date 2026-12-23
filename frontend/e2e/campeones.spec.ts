import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'

test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

const NOMBRES = [
  'Nunu y Willump', 'Aurelion Sol', 'Ahri', 'Aatrox', 'Akali', 'Alistar', 'Amumu', 'Anivia', 'Annie', 'Ashe',
  'Bardo', 'Blitzcrank', 'Brand', 'Braum', 'Caitlyn', 'Camille', 'Cassiopeia', "Cho'Gath", 'Corki', 'Darius',
]

const CATALOGO = {
  data: Object.fromEntries(NOMBRES.map((name, i) => [`C${i + 1}`, { key: String(i + 1), id: `C${i + 1}`, name }])),
}

// PNG liso de 8x8: nada sale a la red real.
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAgAAAAICAIAAABLbSncAAAAEUlEQVR4nGPwiq3CihiGlgQAL2xIQbUbghwAAAAASUVORK5CYII=', 'base64')

async function simular(page: Page) {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => {
    const url = r.request().url()
    if (url.endsWith('versions.json')) return r.fulfill({ json: ['26.23.1'] })
    if (url.endsWith('champion.json')) return r.fulfill({ json: CATALOGO })
    return r.fulfill({ status: 200, contentType: 'image/png', body: PNG })
  })
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  await page.route('**/leaderboard?**', (r) => (r.request().resourceType() === 'document' ? r.fallback() : r.fulfill({ status: 404, json: {} })))
}

const celdas = (page: Page) => page.getByRole('tabpanel').getByRole('listitem')

test('campeones: del menú a la grilla; la pestaña Leaderboard no navega y la entrada del menú sí', async ({ page }) => {
  await simular(page)
  await page.goto('/')
  const menu = page.getByRole('navigation', { name: 'Navegación principal' })
  await menu.getByRole('link', { name: 'Campeones' }).click()
  await expect(page).toHaveURL(/\/campeones$/)
  await expect(page.getByRole('heading', { level: 1, name: 'Campeones' })).toBeVisible()
  await expect(celdas(page)).toHaveCount(NOMBRES.length)
  await expect(celdas(page).first()).toHaveText('Aatrox')

  const proxima = page.getByRole('tab', { name: 'Leaderboard Próximamente' })
  await expect(proxima).toBeDisabled()
  // force: Playwright no hace clic en un botón deshabilitado.
  await proxima.click({ force: true })
  await expect(page).toHaveURL(/\/campeones$/)
  await expect(page.getByRole('tab', { name: 'Campeones' })).toHaveAttribute('aria-selected', 'true')

  await menu.getByRole('link', { name: 'Leaderboard' }).click()
  await expect(page).toHaveURL(/\/leaderboard$/)
  await expect(page.getByRole('heading', { level: 1, name: 'Leaderboard' })).toBeVisible()
})

/** Cuántas celdas comparten la primera fila. */
const porFila = (page: Page) =>
  celdas(page).evaluateAll((els) => els.filter((e) => e.getBoundingClientRect().top === els[0].getBoundingClientRect().top).length)

test('campeones a 1920px: 8 por fila', async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 })
  await simular(page)
  await page.goto('/campeones')
  await expect(celdas(page)).toHaveCount(NOMBRES.length)
  expect(await porFila(page)).toBe(8)
})

for (const [ancho, minimo] of [[360, 3], [390, 3], [1440, 6]]) {
  test(`campeones a ${ancho}px: sin desborde, con al menos ${minimo} por fila y los nombres dentro de su celda`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 844 })
    await simular(page)
    await page.goto('/campeones')
    await expect(celdas(page)).toHaveCount(NOMBRES.length)
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0)
    expect(await porFila(page)).toBeGreaterThanOrEqual(minimo)
    const recortados = await page
      .locator('.celda-campeon__nombre')
      .evaluateAll((els) => els.filter((e) => e.scrollWidth > e.clientWidth).map((e) => e.textContent))
    expect(recortados).toEqual([])
  })
}

for (const ancho of [360, 1440]) {
  test(`campeones a ${ancho}px: sin violaciones de axe`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await simular(page)
    await page.goto('/campeones')
    await expect(celdas(page)).toHaveCount(NOMBRES.length)
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
  })
}
