import AxeBuilder from '@axe-core/playwright'
import { expect, test } from '@playwright/test'

test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

test('el pie enlaza a privacidad y términos, las páginas cargan en ES y EN y pasan axe', async ({ page }) => {
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  await page.goto('/')

  const pie = page.getByRole('navigation', { name: 'Información legal' })
  await expect(page.getByText(/Riot Games y todas las propiedades asociadas son marcas/)).toBeVisible()

  await pie.getByRole('link', { name: 'Privacidad' }).click()
  await expect(page).toHaveURL(/\/privacidad$/)
  await expect(page.getByRole('heading', { level: 1, name: 'Política de privacidad' })).toBeVisible()
  await expect(page.getByRole('link', { name: 'genlol.business@gmail.com' }).first()).toHaveAttribute(
    'href',
    'mailto:genlol.business@gmail.com',
  )
  for (const ancho of [360, 1440]) {
    await page.setViewportSize({ width: ancho, height: 900 })
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0)
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
  }

  await pie.getByRole('link', { name: 'Términos' }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Términos de uso' })).toBeVisible()
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])

  await page.getByRole('button', { name: /^EN/ }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Terms of use' })).toBeVisible()
  await expect(page.getByText(/all associated properties are trademarks or registered trademarks of Riot Games, Inc\./).first()).toBeVisible()

  // Acceso directo a la URL pública (la que se informa en la solicitud de la production key).
  await page.goto('/privacidad')
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
})

test('las páginas secundarias llegan en su propio chunk, desde el mismo origen (KAN-63)', async ({ page }) => {
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  const scripts: string[] = []
  page.on('request', (r) => {
    if (r.resourceType() === 'script') scripts.push(r.url())
  })
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'GenLoL' })).toBeVisible()
  // El inicio no descarga el código de las páginas secundarias.
  expect(scripts.some((u) => /\/assets\/DocumentoLegal-[\w-]+\.js$/.test(u))).toBe(false)

  await page.getByRole('navigation', { name: 'Información legal' }).getByRole('link', { name: 'Privacidad' }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Política de privacidad' })).toBeVisible()

  const chunk = scripts.find((u) => /\/assets\/DocumentoLegal-[\w-]+\.js$/.test(u))
  expect(chunk).toBeDefined()
  expect(new URL(chunk!).origin).toBe(new URL(page.url()).origin)
})
