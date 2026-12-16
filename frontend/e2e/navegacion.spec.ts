import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'

test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

const sinScrollHorizontal = (page: Page) =>
  page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)

test.beforeEach(async ({ page }) => {
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
})

test('escritorio: navega con el menú expandido y colapsado, y la preferencia sobrevive a la recarga', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 })
  await page.goto('/')
  const menu = page.getByRole('navigation', { name: 'Navegación principal' })

  await expect(menu.getByRole('link', { name: 'Buscar' })).toHaveAttribute('aria-current', 'page')
  await menu.getByRole('link', { name: 'Leaderboard' }).click()
  await expect(page).toHaveURL(/\/leaderboard$/)
  await expect(page.getByRole('heading', { level: 1, name: 'Leaderboard' })).toBeVisible()
  await expect(menu.getByRole('link', { name: 'Leaderboard' })).toHaveAttribute('aria-current', 'page')
  await menu.getByRole('link', { name: 'Buscar' }).click()
  await expect(page).toHaveURL(/\/$/)

  await page.getByRole('button', { name: 'Contraer menú' }).click()
  await expect(page.getByRole('button', { name: 'Expandir menú' })).toHaveAttribute('aria-expanded', 'false')
  // Colapsado: el texto queda solo para lectores y el enlace mide lo de un ícono.
  await expect.poll(async () => (await menu.getByRole('link', { name: 'Leaderboard' }).boundingBox())?.width).toBeLessThan(64)
  await page.reload()
  await expect(page.getByRole('button', { name: 'Expandir menú' })).toBeVisible()

  await menu.getByRole('link', { name: 'Leaderboard' }).click()
  await expect(page).toHaveURL(/\/leaderboard$/)
  expect(await sinScrollHorizontal(page)).toBeLessThanOrEqual(0)
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])

  await page.setViewportSize({ width: 1920, height: 1080 })
  for (const ruta of ['/', '/leaderboard']) {
    await page.goto(ruta)
    expect(await sinScrollHorizontal(page)).toBeLessThanOrEqual(0)
  }
})

test('móvil: la hamburguesa abre el panel, Escape lo cierra y navegar también', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 })
  await page.goto('/')
  const menu = page.getByRole('navigation', { name: 'Navegación principal' })
  await expect(menu).toBeHidden()

  await page.getByRole('button', { name: 'Abrir menú' }).click()
  await expect(menu.getByRole('link', { name: 'Buscar' })).toBeFocused()
  expect(await sinScrollHorizontal(page)).toBeLessThanOrEqual(0)
  await page.keyboard.press('Escape')
  await expect(menu).toBeHidden()
  await expect(page.getByRole('button', { name: 'Abrir menú' })).toBeFocused()

  await page.getByRole('button', { name: 'Abrir menú' }).click()
  await page.getByRole('button', { name: 'Cerrar menú' }).click()
  await expect(menu).toBeHidden()
  await expect(page.getByRole('button', { name: 'Abrir menú' })).toBeFocused()

  await page.getByRole('button', { name: 'Abrir menú' }).click()
  await menu.getByRole('link', { name: 'Leaderboard' }).click()
  await expect(page).toHaveURL(/\/leaderboard$/)
  await expect(menu).toBeHidden()
  expect(await sinScrollHorizontal(page)).toBeLessThanOrEqual(0)
})
