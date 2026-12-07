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

test('Perfil v2 completo: columna lateral con cambio de cola y link de campeón, a 1440 y 360', async ({ page }) => {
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
        historial: { items: [fila('LA2_1'), fila('LA2_2', { gano: false })], pagina: 0, tamano: 20, hayMas: false },
        rangos: [{ cola: solo, tier: 'GOLD', division: 'I', lp: 40, victorias: 30, derrotas: 20, registradoEn: '2026-12-06T00:00:00Z' }],
        temporadas: [],
        forma: { partidas: 2, victorias: 1, winrate: 50, notaPromedio: 6.5, puestoPromedio: 5 },
      },
    }),
  )
  await page.route('**/perfiles/la2/*/lp?**', (r) => {
    const cola = new URL(r.request().url()).searchParams.get('cola')
    const serie =
      cola === '440'
        ? []
        : [
            { fecha: '2026-11-10T00:00:00Z', tier: 'GOLD', division: 'II', lp: 70 },
            { fecha: '2026-11-20T00:00:00Z', tier: 'GOLD', division: 'I', lp: 5 },
            { fecha: '2026-12-01T00:00:00Z', tier: 'GOLD', division: 'I', lp: 40 },
          ]
    return r.fulfill({ json: serie })
  })
  await page.route('**/perfiles/la2/*/resumen?**', (r) => {
    const flex = new URL(r.request().url()).searchParams.get('cola') === '440'
    return r.fulfill({
      json: flex
        ? { campeones: [], jugasteCon: [] }
        : {
            campeones: [{ campeonId: 103, partidas: 2, victorias: 1, winrate: 50, kda: 3.2, notaPromedio: 6.5 }],
            jugasteCon: [{ nombre: 'Compa', etiqueta: 'LAS', partidas: 2, victorias: 1, winrate: 50 }],
          },
    })
  })
  await page.route('**/perfiles/la2/*/personajes/103/rasgos', (r) =>
    r.fulfill({ json: { estado: 'DATOS_INSUFICIENTES', campeonId: 103, rol: null, partidasUsadas: 0, fortalezas: [], puntosDebiles: [] } }),
  )

  for (const ancho of [1440, 360]) {
    await page.setViewportSize({ width: ancho, height: 900 })
    await page.goto('/perfil/la2/Jugador%20Uno-LAS')
    const lateral = columnaLateral(page)
    await expect(lateral.getByRole('figure')).toContainText('Pico: Oro I 40 LP')
    await expect(lateral.getByText('Compa#LAS')).toBeVisible()
    await expect(page.locator('.historial > li')).toHaveCount(2)

    const columnas = await page.locator('.perfil__cuerpo').evaluate((e) => getComputedStyle(e).gridTemplateColumns.split(' ').length)
    expect(columnas, `columnas a ${ancho}px`).toBe(ancho >= 960 ? 2 : 1)
    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde, `desborde a ${ancho}px`).toBeLessThanOrEqual(0)
    const { default: AxeBuilder } = await import('@axe-core/playwright')
    expect((await new AxeBuilder({ page }).analyze()).violations, `axe a ${ancho}px`).toEqual([])

    await lateral.getByRole('button', { name: 'Flex' }).click()
    await expect(lateral.getByText(/Datos insuficientes/)).toBeVisible()
    await expect(lateral.getByText('Todavía no hay partidas en esta cola esta temporada.')).toBeVisible()
    await lateral.getByRole('button', { name: 'Solo/Duo' }).click()
    await expect(lateral.getByRole('figure')).toBeVisible()
  }

  await columnaLateral(page).getByRole('link').filter({ hasText: '2 partidas' }).click()
  await expect(page).toHaveURL(/\/perfil\/la2\/Jugador%20Uno-LAS\/personaje\/103$/)
})

const columnaLateral = (page: Page) => page.getByRole('complementary', { name: 'Resumen del Perfil' })

