import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'
import { simularCampeon } from './datosCampeon'

test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

const panel = (page: Page, nombre: string) => page.getByRole('region', { name: nombre, exact: true })
const desborde = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)

test('campeón: de la grilla a sus estadísticas, cambiar filtros, recargar y Atrás', async ({ page }) => {
  const consultas = await simularCampeon(page)
  await page.goto('/campeones')
  await page.getByRole('link', { name: 'Ahri' }).click()
  await expect(page).toHaveURL(/\/campeones\/103$/)
  await expect(page.getByRole('heading', { level: 1, name: 'Ahri' })).toBeVisible()
  await expect(panel(page, 'Runas')).toContainText('618 de 1102 partidas')
  await expect(page.getByRole('radio', { name: 'Mid' })).toBeChecked()

  await page.getByRole('combobox', { name: 'Rango' }).selectOption('GOLD')
  await page.getByRole('combobox', { name: 'Servidor' }).selectOption('la2')
  // El radio está invisible sobre su ícono: se hace clic en la opción.
  await page.locator('.filtros-campeon__rol[title="Top"]').click()
  await expect(page).toHaveURL(/\/campeones\/103\?tier=GOLD&region=la2&rol=TOP$/)
  await expect.poll(() => consultas.at(-1)).toBe('rol=TOP&tier=GOLD&region=la2')

  await page.reload()
  await expect(page.getByRole('combobox', { name: 'Rango' })).toHaveValue('GOLD')
  await expect(page.getByRole('combobox', { name: 'Servidor' })).toHaveValue('la2')
  await expect(page.getByRole('radio', { name: 'Top' })).toBeChecked()

  await page.goBack()
  await expect(page).toHaveURL(/\?tier=GOLD&region=la2$/)
  await expect(page.getByRole('radio', { name: 'Mid' })).toBeChecked()
  await page.goBack()
  await page.goBack()
  await expect(page).toHaveURL(/\/campeones\/103$/)
  await expect(page.getByRole('combobox', { name: 'Rango' })).toHaveValue('')
  await page.goBack()
  await expect(page).toHaveURL(/\/campeones$/)
})

test('campeón: cambiar un filtro no salta arriba', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 700 })
  await simularCampeon(page)
  await page.goto('/campeones/103')
  await expect(panel(page, 'Runas')).toBeVisible()
  await page.evaluate(() => window.scrollTo(0, 120))
  await page.getByRole('combobox', { name: 'Rango' }).selectOption('GOLD')
  await expect(panel(page, 'Runas')).toBeVisible()
  expect(await page.evaluate(() => window.scrollY)).toBe(120)
})

test('campeón: combinación sin datos, error y reintento', async ({ page }) => {
  await simularCampeon(page)
  await page.goto('/campeones/103?tier=IRON')
  await expect(page.getByText('Sin partidas con estos filtros.')).toHaveCount(8)
  await expect(page.locator('.ficha-campeon__bloques')).not.toContainText('%')

  let caida = true
  await page.route('**/campeones/*/estadisticas**', (r) => (caida ? r.fulfill({ status: 500, json: {} }) : r.fallback()))
  await page.getByRole('combobox', { name: 'Rango' }).selectOption('GOLD')
  await expect(page.getByRole('alert')).toContainText('Algo salió mal')
  caida = false
  await page.getByRole('button', { name: 'Reintentar' }).click()
  await expect(panel(page, 'Runas')).toContainText('618 de 1102 partidas')
})

for (const ancho of [360, 390, 1440]) {
  test(`campeón a ${ancho}px: sin desborde de la página`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 844 })
    await simularCampeon(page)
    await page.goto('/campeones/103?rol=MIDDLE&tier=GOLD&region=la2')
    await expect(panel(page, 'Runas')).toBeVisible()
    await expect(panel(page, 'Habilidades').locator('img').first()).toBeVisible()
    expect(await desborde(page)).toBeLessThanOrEqual(0)
  })
}

for (const idioma of ['es', 'en']) {
  for (const ancho of [360, 1440]) {
    test(`campeón en ${idioma} a ${ancho}px con filtros: sin violaciones de axe`, async ({ page }) => {
      await page.addInitScript((i) => localStorage.setItem('genlol.idioma', i), idioma)
      await page.setViewportSize({ width: ancho, height: 900 })
      await simularCampeon(page)
      await page.goto('/campeones/103?rol=MIDDLE&tier=GOLD&region=la2')
      await expect(panel(page, idioma === 'es' ? 'Objetos' : 'Items')).toBeVisible()
      await expect(panel(page, idioma === 'es' ? 'Habilidades' : 'Abilities').locator('img').first()).toBeVisible()
      expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
    })
  }
}
