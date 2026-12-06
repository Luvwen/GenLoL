import { expect, test } from '@playwright/test'
import AxeBuilder from '@axe-core/playwright'

// Data Dragon se corta: el E2E no depende de la red externa.
test.beforeEach(async ({ page }) => {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => r.abort())
})

for (const ancho of [360, 768, 1440]) {
  test(`sin scroll horizontal a ${ancho}px`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 800 })
    await page.goto('/')

    await expect(page.getByRole('heading', { name: 'GenLoL' })).toBeVisible()
    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde).toBeLessThanOrEqual(0)
  })
}

test.describe('con el navegador en francés', () => {
  test.use({ locale: 'fr-FR' })

  test('arranca en inglés', async ({ page }) => {
    await page.goto('/')

    await expect(page.getByText('How well you played every match.')).toBeVisible()
    await expect(page.getByRole('button', { name: 'EN · English' })).toHaveAttribute('aria-pressed', 'true')
  })
})

test('la página de inicio pasa axe (incluido el contraste)', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'GenLoL' })).toBeVisible()

  const resultado = await new AxeBuilder({ page }).analyze()

  expect(resultado.violations).toEqual([])
})
