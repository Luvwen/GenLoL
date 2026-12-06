import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'

test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

const DESGLOSE = [
  { metrica: 'KDA', valor: 9.5, referencia: 3.2 },
  { metrica: 'PARTICIPACION_KILLS', valor: 0.68, referencia: 0.45 },
  { metrica: 'VISION', valor: 18, referencia: 24 },
]

const participante = (n: number, cambios: Record<string, unknown> = {}) => ({
  nombre: n === 1 ? 'Jugador Uno' : `Jugador ${n}`,
  etiqueta: 'LAS',
  equipo: n <= 5 ? 100 : 200,
  rol: 'MIDDLE',
  campeonId: 100 + n,
  gano: n <= 5,
  abandono: false,
  asesinatos: 5,
  muertes: 3,
  asistencias: 7,
  cs: 180,
  oro: 11000,
  danoCampeones: 20000,
  puntajeVision: 20,
  danoObjetivos: 5000,
  nota: 9 - n * 0.5,
  puesto: n,
  estado: 'EVALUADA',
  desglose: DESGLOSE,
  ...cambios,
})

const partida = (cambios: Record<string, unknown> = {}) => ({
  id: 'LA2_1',
  cola: { id: 420, nombre: 'Clasificatoria Solo/Dúo', evaluable: true },
  inicio: '2026-12-01T20:00:00Z',
  duracionSegundos: 1835,
  versionJuego: '26.23.1',
  remake: false,
  marcada: false,
  versionFormula: 'v1',
  participantes: Array.from({ length: 10 }, (_, i) => participante(i + 1)),
  ...cambios,
})

async function simularApi(page: Page, detalle = partida()) {
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  await page.route('**/partidas/LA2_1', (r) => r.fulfill({ json: detalle }))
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
              cola: detalle.cola,
              inicio: detalle.inicio,
              duracionSegundos: 1835,
              campeonId: 101,
              rol: 'MIDDLE',
              gano: true,
              asesinatos: 5,
              muertes: 3,
              asistencias: 7,
              nota: 8.5,
              puesto: 1,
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
}

test('flujo completo: buscar, abrir el Perfil y ver el detalle con Nota, Puesto y Desglose', async ({ page }) => {
  await simularApi(page)
  await page.goto('/')
  await page.getByLabel('Riot ID').fill('Jugador Uno#LAS')
  await page.getByRole('button', { name: 'Buscar' }).click()

  await page.getByRole('link').filter({ hasText: 'Puesto 1' }).click()

  const tarjeta = page.getByRole('region', { name: 'Jugador Uno#LAS' })
  await expect(tarjeta.getByText('Puesto 1 de 10')).toBeVisible()
  await expect(tarjeta.getByText('Desglose de la Nota')).toBeVisible()
  await expect(tarjeta.getByRole('term')).toHaveCount(3)
  await expect(page.getByRole('row')).toHaveCount(11)

  // Volver al Perfil: el historial sigue ahí.
  await page.goBack()
  await expect(page.getByRole('heading', { name: 'Jugador Uno#LAS' })).toBeVisible()
})

test('una Partida con Abandono se ve marcada y el que abandonó queda último sin Nota', async ({ page }) => {
  const participantes = [
    ...Array.from({ length: 9 }, (_, i) => participante(i + 2, { puesto: i + 1 })),
    participante(1, { abandono: true, estado: 'ABANDONO', nota: null, puesto: 10, desglose: [] }),
  ]
  await simularApi(page, partida({ marcada: true, participantes }))
  await page.goto('/partida/LA2_1?jugador=Jugador%20Uno-LAS')

  await expect(page.getByText(/Partida con un Abandono/).first()).toBeVisible()
  await expect(page.getByRole('row').last()).toContainText('Abandono')
  await expect(page.getByRole('region', { name: 'Jugador Uno#LAS' })).toContainText('abandonó la Partida')
})

for (const ancho of [360, 1440]) {
  test(`el detalle a ${ancho}px no tiene scroll horizontal y pasa axe`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await simularApi(page)
    await page.goto('/partida/LA2_1?jugador=Jugador%20Uno-LAS')
    await expect(page.getByText('Desglose de la Nota')).toBeVisible()

    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde).toBeLessThanOrEqual(0)
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
  })
}
