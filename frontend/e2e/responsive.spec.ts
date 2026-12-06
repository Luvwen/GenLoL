import { expect, test } from '@playwright/test'
import AxeBuilder from '@axe-core/playwright'

for (const ancho of [360, 768, 1440]) {
  test(`sin scroll horizontal a ${ancho}px`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 800 })
    await page.goto('/')

    await expect(page.getByRole('heading', { name: 'GenLoL' })).toBeVisible()
    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde).toBeLessThanOrEqual(0)
  })
}

test('la página de inicio pasa axe (incluido el contraste)', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'GenLoL' })).toBeVisible()

  const resultado = await new AxeBuilder({ page }).analyze()

  expect(resultado.violations).toEqual([])
})
