import { expect, test, type Page } from '@playwright/test'
import AxeBuilder from '@axe-core/playwright'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { simularCampeon } from './datosCampeon'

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

for (const ancho of [360, 1440]) {
  test(`el inicio con búsquedas recientes y "Qué es la Nota" pasa axe a ${ancho}px`, async ({ page }) => {
    await page.addInitScript(() => {
      localStorage.setItem(
        'genlol.recientes',
        JSON.stringify([
          { region: 'la2', nombre: 'Jugador Uno', tag: 'LAS' },
          { region: 'na1', nombre: 'Jugador Largo 16', tag: 'NA1' },
        ]),
      )
    })
    await page.setViewportSize({ width: ancho, height: 800 })
    await page.goto('/')
    await expect(page.getByRole('heading', { name: 'Búsquedas recientes' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Qué es la Nota' })).toBeVisible()

    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde).toBeLessThanOrEqual(0)
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
  })
}

async function simularDataDragon(page: Page) {
  const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAgAAAAICAIAAABLbSncAAAAEUlEQVR4nGPwiq3CihiGlgQAL2xIQbUbghwAAAAASUVORK5CYII=', 'base64')
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => {
    const url = r.request().url()
    if (url.endsWith('versions.json')) return r.fulfill({ json: ['26.23.1'] })
    if (url.endsWith('champion.json')) return r.fulfill({ json: { data: { Ahri: { key: '103', id: 'Ahri', name: 'Ahri' } } } })
    return r.fulfill({ status: 200, contentType: 'image/png', body: png })
  })
}

// La CSP real vive en render.yaml (cabecera de Render); vite preview no la manda, así que se la agrega acá.
const CSP = (readFileSync(resolve('../render.yaml'), 'utf8').match(/Content-Security-Policy\s+value: "([^"]+)"/) ?? [])[1]

for (const ancho of [360, 1440]) {
  test(`el tema v2 respeta la CSP de producción a ${ancho}px`, async ({ page }) => {
    expect(CSP).toContain("style-src 'self'")
    // En local la API está en otro origen: se la permite para que la página del campeón reciba datos.
    const cspLocal = CSP!.replace("connect-src 'self'", "connect-src 'self' http://localhost:8080")
    await page.route('http://localhost:5173/**', async (ruta) => {
      const respuesta = await ruta.fetch()
      const esDocumento = ruta.request().resourceType() === 'document'
      await ruta.fulfill({
        response: respuesta,
        headers: esDocumento ? { ...respuesta.headers(), 'content-security-policy': cspLocal } : respuesta.headers(),
      })
    })
    await page.addInitScript(() => {
      const violaciones: string[] = []
      ;(window as unknown as { violacionesCsp: string[] }).violacionesCsp = violaciones
      document.addEventListener('securitypolicyviolation', (e) => violaciones.push(`${e.violatedDirective} ${e.blockedURI}`))
    })
    await page.setViewportSize({ width: ancho, height: 800 })

    for (const ruta of ['/', '/privacidad', '/campeones', '/campeones/103']) {
      // Con Data Dragon simulado (no abortado) se cargan imágenes de ese host: img-src se prueba de verdad.
      if (ruta === '/campeones') await simularDataDragon(page)
      if (ruta === '/campeones/103') await simularCampeon(page)
      await page.goto(ruta)
      await expect(page.locator('h1').first()).toBeVisible()
      if (ruta === '/campeones') {
        const icono = page.getByRole('tabpanel').locator('img').first()
        await expect.poll(() => icono.evaluate((img: HTMLImageElement) => img.naturalWidth)).toBeGreaterThan(0)
      }
      if (ruta === '/campeones/103') {
        const icono = page.getByRole('region', { name: 'Objetos' }).locator('img').first()
        // Diferida y fuera de la primera pantalla: se trae a la vista.
        await icono.scrollIntoViewIfNeeded()
        await expect.poll(() => icono.evaluate((img: HTMLImageElement) => img.naturalWidth)).toBeGreaterThan(0)
      }
      const violaciones = await page.evaluate(() => (window as unknown as { violacionesCsp: string[] }).violacionesCsp)
      // connect-src se ignora: en local la API está en localhost, no en el host de dev que permite la CSP.
      expect(violaciones.filter((v) => !v.startsWith('connect-src'))).toEqual([])
      expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
    }
  })
}
