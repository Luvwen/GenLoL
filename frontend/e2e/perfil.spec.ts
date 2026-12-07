import { expect, test, type Page } from '@playwright/test'

test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

const fila = (id: string, cambios: Record<string, unknown> = {}) => ({
  id,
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
  ...cambios,
})

async function simularApi(page: Page) {
  // Data Dragon se corta: el E2E no depende de la red externa (queda "Campeón {id}").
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
            fila('LA2_1'),
            fila('LA2_2', { gano: false, marcada: true }),
            fila('LA2_3', { cola: { id: 450, nombre: 'ARAM', evaluable: false }, estado: 'COLA_NO_EVALUABLE', nota: null, puesto: null }),
            fila('LA2_4', { estado: 'REMAKE', gano: false, nota: null, puesto: null }),
          ],
          pagina: 0,
          tamano: 20,
          hayMas: false,
        },
      },
    }),
  )
}

test('el Perfil carga el historial y una fila lleva al detalle', async ({ page }) => {
  await simularApi(page)
  await page.goto('/perfil/la2/Jugador%20Uno-LAS')

  await expect(page.getByRole('heading', { name: 'Jugador Uno#LAS' })).toBeVisible()
  await expect(page.locator('.historial > li')).toHaveCount(4)
  await expect(page.getByText('Sin Nota')).toBeVisible()

  await page.getByRole('link').filter({ hasText: 'Puesto 2' }).first().click()
  await expect(page).toHaveURL(/\/partida\/LA2_1\?jugador=Jugador%20Uno-LAS$/)
})

test('en móvil no hay scroll horizontal y pasa axe', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 })
  await simularApi(page)
  await page.goto('/perfil/la2/Jugador%20Uno-LAS')
  await expect(page.locator('.historial > li')).toHaveCount(4)

  const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  expect(desborde).toBeLessThanOrEqual(0)
  const { default: AxeBuilder } = await import('@axe-core/playwright')
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
})

test('el encabezado muestra rangos, ícono de reemplazo, nivel y forma, y pasa axe a 360 y 1440', async ({ page }) => {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => r.abort())
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  const solo = { id: 420, nombre: 'Ranked Solo/Duo', evaluable: true }
  await page.route('**/perfiles/la2/**', (r) =>
    r.fulfill({
      json: {
        nombre: 'Jugador Uno',
        etiqueta: 'LAS',
        region: 'la2',
        ultimaActualizacion: null,
        proximaActualizacion: null,
        historial: { items: [fila('LA2_1')], pagina: 0, tamano: 20, hayMas: false },
        iconoId: 4568,
        nivel: 312,
        rangos: [{ cola: solo, tier: 'CHALLENGER', division: null, lp: 1450, victorias: 300, derrotas: 200, registradoEn: '2026-12-06T00:00:00Z' }],
        temporadas: [{ temporada: '2026-S2', nombre: 'Split 2', cola: solo, tier: 'GRANDMASTER', division: null, lp: 800 }],
        forma: { partidas: 20, victorias: 13, winrate: 65, notaPromedio: 7.4, puestoPromedio: 3.1 },
      },
    }),
  )

  for (const ancho of [360, 1440]) {
    await page.setViewportSize({ width: ancho, height: 900 })
    await page.goto('/perfil/la2/Jugador%20Uno-LAS')
    const rangos = page.getByRole('list', { name: 'Rangos' })
    await expect(rangos.getByRole('listitem')).toHaveText(['Solo/Duo Retador 1450 LP', 'Flex Sin rango', '2026-S2 Solo/Duo Gran Maestro'])
    await expect(page.getByRole('heading', { name: 'Últimas 20 partidas evaluables' })).toBeVisible()
    await expect(page.getByTestId('icono-reemplazo')).toHaveText('J')
    await expect(page.locator('.icono-perfil__nivel')).toHaveText('Nivel 312')

    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde, `desborde a ${ancho}px`).toBeLessThanOrEqual(0)
    const { default: AxeBuilder } = await import('@axe-core/playwright')
    expect((await new AxeBuilder({ page }).analyze()).violations, `axe a ${ancho}px`).toEqual([])
  }
})

