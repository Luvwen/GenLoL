import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'

test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

const RASGOS = {
  estado: 'OK',
  campeonId: 103,
  rol: 'MIDDLE',
  partidasUsadas: 18,
  fortalezas: [{ rasgo: 'CS_10', valor: 80, media: 50, diferenciaPorcentual: 60, muestra: 40 }],
  puntosDebiles: [{ rasgo: 'MUERTES', valor: 0.4, media: 0.21, diferenciaPorcentual: -92, muestra: 40 }],
}

async function simularApi(page: Page, rasgos: { status: number; json: unknown }) {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => r.abort())
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  await page.route('**/perfiles/la2/**', (r) =>
    r.fulfill({
      json: {
        nombre: 'Jugador Uno',
        etiqueta: 'LAS',
        region: 'la2',
        ultimaActualizacion: null,
        proximaActualizacion: null,
        historial: {
          items: [
            {
              id: 'LA2_1',
              cola: { id: 420, nombre: 'Clasificatoria Solo/Dúo', evaluable: true },
              inicio: '2026-12-01T20:00:00Z',
              duracionSegundos: 1835,
              campeonId: 103,
              rol: 'MIDDLE',
              gano: true,
              asesinatos: 8,
              muertes: 2,
              asistencias: 11,
              nota: 7.85,
              puesto: 2,
              estado: 'EVALUADA',
              marcada: false,
            },
          ],
          pagina: 0,
          tamano: 20,
          hayMas: false,
        },
      },
    }),
  )
  // Registrada después: gana sobre la anterior para la ruta de rasgos.
  await page.route('**/perfiles/la2/*/personajes/*/rasgos', (r) => r.fulfill(rasgos))
}

test('del historial a los rasgos del personaje y de vuelta al Perfil, con teclado y axe', async ({ page }) => {
  await simularApi(page, { status: 200, json: RASGOS })
  await page.goto('/perfil/la2/Jugador%20Uno-LAS')

  const enlace = page.getByRole('link', { name: 'Tu estilo con Campeón 103' })
  await enlace.focus()
  await page.keyboard.press('Enter')

  await expect(page).toHaveURL(/\/perfil\/la2\/Jugador%20Uno-LAS\/personaje\/103$/)
  await expect(page.getByRole('heading', { level: 1, name: 'Campeón 103' })).toBeVisible()
  await expect(page.getByText('Basado en tus 18 Partidas de Solo/Duo y Flex de esta temporada con este personaje en Mid.')).toBeVisible()
  await expect(page.getByText('CS a los 10 minutos')).toBeVisible()
  await expect(page.getByText('muere un 92 % más que la media')).toBeVisible()

  for (const ancho of [360, 1440]) {
    await page.setViewportSize({ width: ancho, height: 900 })
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0)
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
  }

  await page.getByRole('link', { name: 'Volver al Perfil' }).click()
  await expect(page.getByRole('heading', { name: 'Jugador Uno#LAS' })).toBeVisible()
})

test('acceso directo: error con reintento, datos insuficientes y personaje inválido', async ({ page }) => {
  let respuesta = { status: 500, json: {} as unknown }
  await simularApi(page, { status: 200, json: {} })
  await page.route('**/perfiles/la2/*/personajes/*/rasgos', (r) => r.fulfill(respuesta))

  await page.goto('/perfil/la2/Jugador%20Uno-LAS/personaje/103')
  await expect(page.getByRole('alert')).toContainText('Algo salió mal')
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])

  respuesta = {
    status: 200,
    json: { estado: 'DATOS_INSUFICIENTES', campeonId: 103, rol: null, partidasUsadas: 0, fortalezas: [], puntosDebiles: [] },
  }
  await page.getByRole('button', { name: 'Reintentar' }).click()
  await expect(page.getByText('Todavía no jugaste Solo/Duo ni Flex con este personaje esta temporada.')).toBeVisible()
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])

  await page.goto('/perfil/la2/Jugador%20Uno-LAS/personaje/abc')
  await expect(page.getByRole('heading', { name: 'Página no encontrada' })).toBeVisible()
})
