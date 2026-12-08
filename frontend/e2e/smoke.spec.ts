import { expect, test } from '@playwright/test'

// Solo contra un entorno desplegado: en local la API no está levantada.
test.skip(!process.env.SMOKE_BASE_URL, 'requiere SMOKE_BASE_URL')

test('el frontend carga y llega al health de la API', async ({ page }) => {
  await page.goto('/')

  await expect(page.getByRole('heading', { name: 'GenLoL' })).toBeVisible()
  await expect(page.getByTestId('api-status')).toHaveText('Conectada', { timeout: 90_000 })
})
