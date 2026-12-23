import { expect, test, type Page } from '@playwright/test'
import { imagenesCargadas, simularCampeon } from './datosCampeon'

/*
 * Regresión visual (KAN-64): capturas de las pantallas principales a 360 y 1440 px. El refactor a
 * @layer + nesting se comparó contra capturas del CSS anterior con 0 diferencias; la línea base
 * actual suma solo scrollbar-gutter a 1440 (la franja de la barra) y text-wrap: balance (títulos). Las
 * capturas son por plataforma: solo contra el build local.
 */
test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

const participante = (n: number) => ({
  nombre: n === 1 ? 'Jugador Uno' : `Jugador ${n}`,
  etiqueta: 'LAS',
  equipo: n <= 5 ? 100 : 200,
  rol: ['TOP', 'JUNGLE', 'MIDDLE', 'BOTTOM', 'UTILITY'][(n - 1) % 5],
  campeonId: 100 + n,
  gano: n <= 5,
  abandono: false,
  asesinatos: n,
  muertes: 3,
  asistencias: 7,
  cs: 150 + n * 5,
  oro: 10000 + n * 300,
  danoCampeones: 15000 + n * 1000,
  puntajeVision: 20,
  danoObjetivos: 5000,
  nota: 9 - n * 0.5,
  puesto: n,
  estado: 'EVALUADA',
  desglose: [
    { metrica: 'KDA', valor: 4.2, referencia: 2.6 },
    { metrica: 'PARTICIPACION_KILLS', valor: 0.64, referencia: 0.48 },
    { metrica: 'VISION', valor: 18, referencia: 24 },
  ],
  rasgos:
    n === 1
      ? {
          estado: 'CLASIFICADO',
          fortalezas: [{ rasgo: 'CS_10', valor: 80, media: 50, diferenciaPorcentual: 60, muestra: 40 }],
          puntosDebiles: [{ rasgo: 'MUERTES', valor: 0.4, media: 0.21, diferenciaPorcentual: -92, muestra: 40 }],
        }
      : { estado: 'SIN_DATOS', fortalezas: [], puntosDebiles: [] },
  items: [3089, 3020, 3157, null, null, null, 3340],
  hechizo1: 4,
  hechizo2: 14,
  runaPrincipal: 8112,
  estiloSecundario: 8300,
  build: {
    estiloPrincipal: 8100,
    runasPrincipales: [8112, 8139, 8138, 8135],
    runasSecundarias: [8304, 8345],
    fragmentos: [5008, 5010, 5013],
    compras: [
      { segundo: 12, itemId: 1055, venta: false },
      { segundo: 14, itemId: 2003, venta: false },
      ...[250, 420, 610, 790, 980, 1150, 1400, 1620].flatMap((segundo) => [
        { segundo, itemId: 1001, venta: false },
        { segundo: segundo + 2, itemId: 1052, venta: false },
        { segundo: segundo + 3, itemId: 3089, venta: false },
      ]),
      { segundo: 1410, itemId: 1055, venta: true },
    ],
    habilidades: [1, 3, 2, 1, 1, 4, 1, 3, 1, 3, 4, 3, 3, 2, 2, 4],
  },
})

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

async function simular(page: Page) {
  // Reloj fijo: los textos relativos ("hace 7 días") no cambian de un día a otro.
  await page.clock.setFixedTime(new Date('2026-12-08T12:00:00Z'))
  // Data Dragon cortado: sin red externa, queda "Campeón {id}" (estable).
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => r.abort())
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  await page.route('**/partidas/LA2_1', (r) =>
    r.fulfill({
      json: {
        id: 'LA2_1',
        cola: { id: 420, nombre: 'Clasificatoria Solo/Dúo', evaluable: true },
        inicio: '2026-12-01T20:00:00Z',
        duracionSegundos: 1835,
        versionJuego: '26.23.1',
        remake: false,
        marcada: false,
        versionFormula: 'v1',
        participantes: Array.from({ length: 10 }, (_, i) => participante(i + 1)),
      },
    }),
  )
  await page.route('**/perfiles/la2/**', (r) => {
    const url = new URL(r.request().url())
    if (url.pathname.endsWith('/resumen') || url.pathname.endsWith('/lp')) return r.fulfill({ status: 404, json: {} })
    return r.fulfill({
      json: {
        nombre: 'Jugador Uno',
        etiqueta: 'LAS',
        region: 'la2',
        ultimaActualizacion: null,
        proximaActualizacion: null,
        historial: {
          items: [
            fila('LA2_1', { nota: 9.6, puesto: 1 }),
            fila('LA2_2', { gano: false, marcada: true, nota: 4.1, puesto: 9 }),
            fila('LA2_3', { cola: { id: 450, nombre: 'ARAM', evaluable: false }, estado: 'COLA_NO_EVALUABLE', nota: null, puesto: null }),
            fila('LA2_4', { estado: 'REMAKE', gano: false, nota: null, puesto: null }),
            fila('LA2_5', { nota: 8.3, puesto: 1 }),
          ],
          pagina: 0,
          tamano: 20,
          hayMas: false,
        },
      },
    })
  })
}

const PANTALLAS = [
  { nombre: 'inicio', url: '/', listo: (p: Page) => p.getByRole('heading', { name: 'GenLoL' }) },
  { nombre: 'perfil', url: '/perfil/la2/Jugador%20Uno-LAS', listo: (p: Page) => p.getByRole('heading', { name: 'Jugador Uno#LAS' }) },
  {
    nombre: 'detalle-equipos',
    url: '/partida/LA2_1?vista=equipos',
    listo: (p: Page) => p.getByRole('heading', { name: 'Clasificatoria Solo/Dúo' }),
  },
  {
    nombre: 'detalle-rasgos',
    url: '/partida/LA2_1?jugador=Jugador%20Uno-LAS&vista=rasgos',
    listo: (p: Page) => p.getByRole('heading', { name: 'Jugador Uno#LAS' }),
  },
  {
    nombre: 'detalle-build',
    url: '/partida/LA2_1?jugador=Jugador%20Uno-LAS&vista=build',
    listo: (p: Page) => p.getByRole('heading', { name: 'Jugador Uno#LAS' }),
  },
  { nombre: 'privacidad', url: '/privacidad', listo: (p: Page) => p.getByRole('heading', { level: 1, name: 'Política de privacidad' }) },
]

/** Data Dragon propio de la grilla (KAN-109): catálogo corto e íconos lisos. Gana a la ruta que aborta. */
async function simularCatalogo(page: Page) {
  const nombres = ['Aatrox', 'Ahri', 'Akali', 'Alistar', 'Amumu', 'Anivia', 'Annie', 'Ashe', 'Aurelion Sol', 'Bardo', 'Nunu y Willump', 'Zyra']
  const data = Object.fromEntries(nombres.map((name, i) => [`C${i + 1}`, { key: String(i + 1), id: `C${i + 1}`, name }]))
  const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAgAAAAICAIAAABLbSncAAAAEUlEQVR4nGPwiq3CihiGlgQAL2xIQbUbghwAAAAASUVORK5CYII=', 'base64')
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => {
    const url = r.request().url()
    if (url.endsWith('versions.json')) return r.fulfill({ json: ['26.23.1'] })
    if (url.endsWith('champion.json')) return r.fulfill({ json: { data } })
    return r.fulfill({ status: 200, contentType: 'image/png', body: png })
  })
}

for (const ancho of [360, 1440]) {
  test(`campeones a ${ancho}px se ve igual que la línea base`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await simular(page)
    await simularCatalogo(page)
    await page.goto('/campeones')
    await expect(page.getByText('Zyra')).toBeVisible()
    await expect(page.getByText('Conectada')).toBeVisible()
    await expect
      .poll(() => page.evaluate(() => [...document.images].every((i) => i.complete && i.naturalWidth > 0)))
      .toBe(true)
    await expect(page).toHaveScreenshot(`campeones-${ancho}.png`, { fullPage: true })
  })
}

for (const ancho of [360, 1440]) {
  test(`campeón a ${ancho}px se ve igual que la línea base`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await simularCampeon(page)
    await page.goto('/campeones/103')
    await expect(page.getByRole('region', { name: 'Objetos' })).toBeVisible()
    await expect(page.getByRole('region', { name: 'Habilidades' }).locator('img').first()).toBeVisible()
    await expect(page.getByText('Conectada')).toBeVisible()
    await expect.poll(() => imagenesCargadas(page)).toBe(true)
    await expect(page).toHaveScreenshot(`campeon-${ancho}.png`, { fullPage: true })
  })
}

for (const ancho of [360, 1440]) {
  for (const pantalla of PANTALLAS) {
    test(`${pantalla.nombre} a ${ancho}px se ve igual que la línea base`, async ({ page }) => {
      await page.setViewportSize({ width: ancho, height: 900 })
      await simular(page)
      await page.goto(pantalla.url)
      await expect(pantalla.listo(page)).toBeVisible()
      await expect(page.getByText('Conectada')).toBeVisible()
      await expect(page).toHaveScreenshot(`${pantalla.nombre}-${ancho}.png`, { fullPage: true })
    })
  }
}

for (const ancho of [360, 1440]) {
  test(`a ${ancho}px se aplican scrollbar-gutter, text-wrap y dvh, sin scroll horizontal (KAN-64)`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await simular(page)
    await page.goto('/perfil/la2/Jugador%20Uno-LAS')
    await expect(page.getByRole('heading', { name: 'Jugador Uno#LAS' })).toBeVisible()

    const estilos = await page.evaluate(() => {
      const css = (el: Element | null) => (el ? getComputedStyle(el) : null)
      const titulo = css(document.querySelector('h1'))
      return {
        gutter: css(document.documentElement)?.scrollbarGutter,
        balance: titulo?.textWrapStyle ?? titulo?.getPropertyValue('text-wrap'),
        altoLayout: css(document.querySelector('.layout'))?.minHeight,
        desborde: document.documentElement.scrollWidth - document.documentElement.clientWidth,
      }
    })
    // La reserva de la barra solo va en pantallas anchas (en móvil la barra se superpone).
    expect(estilos.gutter).toBe(ancho >= 768 ? 'stable' : 'auto')
    expect(estilos.balance).toContain('balance')
    // 100dvh resuelto: el alto visible de la ventana.
    expect(estilos.altoLayout).toBe('900px')
    expect(estilos.desborde).toBeLessThanOrEqual(0)
  })
}
