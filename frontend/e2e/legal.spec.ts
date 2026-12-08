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

test('cada página secundaria llega en su propio chunk, desde el mismo origen (KAN-63)', async ({ page }) => {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => r.abort())
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  // Respuestas mínimas: alcanza con que cada página monte (las llamadas sin datos quedan en error).
  await page.route('**/perfiles/**', (r) => r.fulfill({ status: 404, json: { codigo: 'PERFIL_NO_ENCONTRADO' } }))
  await page.route('**/partidas/**', (r) => r.fulfill({ status: 404, json: { codigo: 'PARTIDA_NO_ENCONTRADA' } }))
  const scripts: string[] = []
  page.on('request', (r) => {
    if (r.resourceType() === 'script') scripts.push(r.url())
  })
  // '/assets/Perfil-' no confunde con '/assets/PerfilPersonaje-'.
  const chunk = (nombre: string) => scripts.find((u) => u.includes(`/assets/${nombre}-`) && u.endsWith('.js'))

  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'GenLoL' })).toBeVisible()
  // El inicio no descarga el código de las páginas secundarias.
  for (const nombre of ['DocumentoLegal', 'Perfil', 'PerfilPersonaje', 'DetallePartida']) expect(chunk(nombre)).toBeUndefined()

  const visitas = [
    { nombre: 'DocumentoLegal', url: '/privacidad' },
    { nombre: 'Perfil', url: '/perfil/la2/Jugador%20Uno-LAS' },
    { nombre: 'PerfilPersonaje', url: '/perfil/la2/Jugador%20Uno-LAS/personaje/103' },
    { nombre: 'DetallePartida', url: '/partida/LA2_1' },
  ]
  for (const { nombre, url } of visitas) {
    await page.goto(url)
    await expect.poll(() => chunk(nombre)).toBeDefined()
    expect(new URL(chunk(nombre)!).origin).toBe(new URL(page.url()).origin)
  }
})
