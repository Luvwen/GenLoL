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
  rasgos:
    n === 1
      ? {
          estado: 'CLASIFICADO',
          fortalezas: [{ rasgo: 'CS_10', valor: 80, media: 50, diferenciaPorcentual: 60, muestra: 40 }],
          puntosDebiles: [{ rasgo: 'MUERTES', valor: 0.4, media: 0.21, diferenciaPorcentual: -92, muestra: 40 }],
        }
      : { estado: 'SIN_DATOS', fortalezas: [], puntosDebiles: [] },
  ...cambios,
})

/** Build de KAN-69: runas completas, compras con una venta y habilidades por nivel. */
const BUILD = {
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
}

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

// PNG de 1×1 para las imágenes de campeones.
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=', 'base64')

/** Data Dragon simulado (KAN-35); sin él, sus pedidos se cortan y queda "Campeón {id}". */
async function simularDataDragon(page: Page, disponible = true) {
  const pedidos: { url: string; referer?: string; cookie?: string }[] = []
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => {
    const req = r.request()
    pedidos.push({ url: req.url(), referer: req.headers()['referer'], cookie: req.headers()['cookie'] })
    if (!disponible) return r.abort()
    const url = req.url()
    if (url.endsWith('/api/versions.json')) return r.fulfill({ json: ['26.23.1'] })
    if (url.endsWith('/champion.json'))
      return r.fulfill({ json: { data: { Ahri: { key: '101', id: 'Ahri', name: 'Ahri' }, Annie: { key: '102', id: 'Annie', name: 'Annie' } } } })
    if (url.endsWith('/item.json'))
      return r.fulfill({
        json: {
          data: {
            '3089': { name: 'Sombrero', image: { full: '3089.png' } },
            '1': { name: 'Escapada', image: { full: '../../../evil.png' } },
            '2': { name: 'Externo', image: { full: 'https://evil.example/x.png' } },
          },
        },
      })
    if (url.endsWith('/summoner.json') || url.endsWith('/runesReforged.json')) return r.fulfill({ status: 404 })
    return r.fulfill({ body: PNG, contentType: 'image/png' })
  })
  return pedidos
}

async function simularApi(page: Page, detalle = partida()) {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => r.abort())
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
              // 3089 existe; 1 y 2 vienen en item.json con rutas maliciosas y se descartan (KAN-48).
              items: [3089, 1, 2, null, null, null, null],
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

  // La fila se despliega en el historial (KAN-68); "Ver Partida" lleva a la página completa.
  await page.locator('.fila-partida').filter({ hasText: 'Puesto 1' }).click()
  await expect(page.locator('.participante')).toHaveCount(10)
  // "Ver Partida ↗" abre otra pestaña (KAN-84); acá se sigue en la misma, con las rutas ya simuladas.
  const verPartida = page.getByRole('link', { name: /^Ver Partida/ })
  await expect(verPartida).toHaveAttribute('target', '_blank')
  await page.goto((await verPartida.getAttribute('href'))!)
  await expect(page.getByRole('tab', { name: 'Resumen' })).toHaveAttribute('aria-selected', 'true')
  await page.getByRole('tab', { name: 'Nota y rasgos' }).click()

  const tarjeta = page.getByRole('region', { name: 'Jugador Uno#LAS' })
  await expect(tarjeta.getByText('Puesto 1 de 10')).toBeVisible()
  await expect(tarjeta.getByText('Desglose de la Nota')).toBeVisible()
  // Desglose vs tier (KAN-87): una barra por métrica, con su nombre en el texto accesible.
  const metricas = tarjeta.locator('.vs-tier__metricas')
  await expect(metricas.getByRole('img')).toHaveCount(3)
  for (const nombre of ['KDA', 'Participación en kills', 'Puntaje de visión']) {
    await expect(metricas.getByRole('img', { name: nombre })).toHaveCount(1)
  }
  // Estilo de juego del consultado: Fortalezas y Puntos débiles, con "muere poco" en palabras.
  const estilo = tarjeta.getByRole('region', { name: 'Estilo de juego' })
  await expect(estilo.getByText('CS a los 10 minutos')).toBeVisible()
  await expect(estilo.getByText('muere un 92 % más que la media')).toBeVisible()
  await page.getByRole('tab', { name: 'Resumen' }).click()
  await expect(page.locator('.participante')).toHaveCount(10)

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
  await page.goto('/partida/LA2_1?jugador=Jugador%20Uno-LAS&vista=rasgos')

  await expect(page.getByText(/Partida con un Abandono/).first()).toBeVisible()
  await expect(page.getByRole('region', { name: 'Jugador Uno#LAS' })).toContainText('abandonó la Partida')
  await page.getByRole('tab', { name: 'Resumen' }).click()
  await expect(page.getByRole('region', { name: /^Equipo azul/ }).getByRole('listitem').last()).toContainText('Abandono')
})

/** Detalle v2 completo (KAN-47): equipos con objetivos y equipamiento, con un duo y rasgos para Jugador 7. */
const partidaV2 = () =>
  partida({
    equipos: [
      { equipo: 100, gano: true, asesinatos: 25, torres: 9, inhibidores: 2, dragones: 3, heraldos: 1, barones: 1 },
      { equipo: 200, gano: false, asesinatos: 25, torres: 3, inhibidores: 0, dragones: 1, heraldos: 0, barones: 0 },
    ],
    participantes: Array.from({ length: 10 }, (_, i) =>
      participante(i + 1, {
        items: [3089, null, 3020, null, null, null, 3340],
        hechizo1: 4,
        hechizo2: 14,
        runaPrincipal: 8112,
        estiloSecundario: 8300,
        nivelCampeon: 16,
        build: BUILD,
        danoCampeones: 8000 + i * 3000,
        duo: i === 5 || i === 6,
        ...(i === 6
          ? {
              rasgos: {
                estado: 'CLASIFICADO',
                fortalezas: [{ rasgo: 'VISION_NEGADA', valor: 1, media: 0.5, diferenciaPorcentual: 100, muestra: 40 }],
                puntosDebiles: [],
              },
            }
          : {}),
      }),
    ),
  })

for (const ancho of [360, 1440]) {
  test(`detalle v2 a ${ancho}px: dos equipos apilados, rasgos de otro participante, sin desborde y con axe`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await simularApi(page, partidaV2())
    const violacionesCsp: string[] = []
    page.on('console', (m) => {
      if (/Content Security Policy/i.test(m.text())) violacionesCsp.push(m.text())
    })
    await page.goto('/partida/LA2_1?jugador=Jugador%20Uno-LAS&vista=rasgos')
    await expect(page.getByText('Desglose de la Nota')).toBeVisible()
    expect((await new AxeBuilder({ page }).analyze()).violations, 'axe en rasgos').toEqual([])

    await page.getByRole('tab', { name: 'Nota y rasgos' }).focus()
    await page.keyboard.press('ArrowLeft')
    const azul = page.getByRole('region', { name: 'Equipo azul Victoria' })
    const rojo = page.getByRole('region', { name: 'Equipo rojo Derrota' })
    await expect(azul).toContainText('Torres9')
    await expect(rojo).toContainText('Dragones1')
    await expect(page.locator('.participante')).toHaveCount(10)
    await expect(rojo.getByText('duo probable')).toHaveCount(2)
    const columnas = await page.locator('.equipos-partida').evaluate((e) => getComputedStyle(e).gridTemplateColumns.split(' ').length)
    expect(columnas, `columnas a ${ancho}px`).toBe(1)
    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde, `desborde a ${ancho}px`).toBeLessThanOrEqual(0)
    expect((await new AxeBuilder({ page }).analyze()).violations, 'axe en equipos').toEqual([])
    // KAN-98: Nota y Puesto de los 10 completos, a la vista sin desplazar la tabla y dentro de la pantalla.
    await expect(rojo.locator('.calificacion__nota', { hasText: /^Nota 4,5$/ })).toBeVisible()
    await expect(rojo.locator('.calificacion__puesto', { hasText: /^Puesto 10$/ })).toBeVisible()
    const cortados = await page.locator('.equipo-partida__tabla').evaluateAll((tablas) =>
      tablas.flatMap((tabla) => {
        const borde = Math.min(tabla.getBoundingClientRect().right, window.innerWidth)
        return [...tabla.querySelectorAll('.participante__nota *:not(.solo-lector)')]
          .filter((e) => e.scrollWidth > e.clientWidth || e.getBoundingClientRect().right > borde + 0.5)
          .map((e) => e.textContent)
      }),
    )
    expect(cortados, `Nota y Puesto cortados a ${ancho}px`).toEqual([])
    expect(await page.locator('.equipo-partida__tabla').evaluateAll((ts) => ts.filter((t) => t.scrollWidth > t.clientWidth).length)).toBe(0)

    await rojo.getByRole('button', { name: 'Jugador 7#LAS' }).click()
    const tarjeta = page.getByRole('region', { name: 'Jugador 7#LAS' })
    await expect(tarjeta.getByText('Visión negada')).toBeVisible()
    await expect(page).toHaveURL(/jugador=Jugador(\+|%20)7-LAS/)

    // Build (KAN-70): sigue el elegido, a la vista en la lista aunque sea del segundo equipo.
    await page.getByRole('tab', { name: 'Build' }).click()
    const build = page.getByRole('region', { name: 'Jugador 7#LAS' })
    await expect(build.getByRole('img', { name: 'Fuerza adaptable' })).toBeVisible()
    await expect(build.getByText('Venta')).toHaveCount(1)
    await expect(build.getByRole('table')).toBeVisible()
    await expect(page.getByRole('button', { name: /Jugador 7#LAS/ })).toBeInViewport({ ratio: 1 })
    const sinDesborde = () => page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(await sinDesborde(), `desborde en Build a ${ancho}px`).toBeLessThanOrEqual(0)
    // La grilla y la lista se desplazan dentro de su recuadro.
    const seDesplaza = (s: string) => page.locator(s).evaluate((e) => e.scrollWidth > e.clientWidth)
    expect(await seDesplaza('.build__grilla')).toBe(true) // la pestaña Build ocupa un tercio (KAN-82): la grilla siempre se desplaza
    expect(await seDesplaza('.personajes')).toBe(ancho === 360)
    expect((await new AxeBuilder({ page }).analyze()).violations, 'axe en Build').toEqual([])

    await page.getByRole('button', { name: /Jugador 2#LAS/ }).click()
    await page.getByRole('tab', { name: 'Nota y rasgos' }).click()
    await expect(page.getByRole('region', { name: 'Jugador 2#LAS' }).getByText('Puesto 2 de 10')).toBeVisible()
    expect(await sinDesborde(), `desborde en Nota y rasgos a ${ancho}px`).toBeLessThanOrEqual(0)
    expect(violacionesCsp).toEqual([])
  })
}

test('una Partida vieja, sin build, muestra lo guardado y el aviso (KAN-70)', async ({ page }) => {
  await simularApi(page, partida({ participantes: partidaV2().participantes.map((p) => ({ ...p, build: null })) }))
  await page.goto('/partida/LA2_1?jugador=Jugador%20Uno-LAS&vista=build')

  const build = page.getByRole('region', { name: 'Jugador Uno#LAS' })
  await expect(build.getByText(/faltan las runas completas/)).toBeVisible()
  await expect(build.getByRole('img', { name: 'Objeto 3089' })).toBeVisible()
  await expect(build.getByText('Runa 8112')).toBeVisible()
  await expect(build.getByRole('table')).toHaveCount(0)
})

test('el historial y el detalle muestran nombre e imagen del campeón desde Data Dragon, sin Referer', async ({ page }) => {
  await simularApi(page)
  const pedidos = await simularDataDragon(page)
  const hosts = new Set<string>()
  page.on('request', (req) => hosts.add(new URL(req.url()).host))
  const violacionesCsp: string[] = []
  page.on('console', (m) => {
    if (/Content Security Policy/i.test(m.text())) violacionesCsp.push(m.text())
  })
  await page.goto('/perfil/la2/Jugador%20Uno-LAS')

  const fila = page.locator('.fila-partida').filter({ hasText: 'Puesto 1' })
  await expect(fila.getByRole('img', { name: 'Ahri' })).toBeVisible()
  // Ítems: el bueno con su imagen; los de rutas maliciosas quedan como marcador y nunca se piden.
  await expect(fila.getByRole('img', { name: 'Sombrero' })).toHaveAttribute('src', /\/cdn\/26\.23\.1\/img\/item\/3089\.png$/)
  await expect(fila.getByRole('img', { name: 'Objeto 1' })).toBeVisible()
  await expect(fila.getByRole('img', { name: 'Objeto 2' })).toBeVisible()
  expect(pedidos.some((p) => /evil/.test(p.url))).toBe(false)
  expect([...hosts].filter((h) => h !== 'ddragon.leagueoflegends.com' && !/^(localhost|127\.0\.0\.1)(:\d+)?$/.test(h))).toEqual([])
  expect(violacionesCsp).toEqual([])
  await fila.click()

  const filaAhri = page.locator('.participante').filter({ hasText: 'Jugador Uno' })
  await expect(filaAhri.getByRole('img', { name: 'Ahri' })).toHaveAttribute('src', /\/cdn\/26\.23\.1\/img\/champion\/Ahri\.png$/)
  await expect(page.locator('.participante').filter({ hasText: 'Jugador 2' }).getByRole('img', { name: 'Annie' })).toBeVisible()
  // Sin catálogo para el id 103: marcador con el texto de respaldo.
  await expect(page.getByRole('img', { name: 'Campeón 103' })).toBeVisible()

  expect(pedidos.length).toBeGreaterThan(0)
  for (const pedido of pedidos) {
    expect(pedido.referer).toBeUndefined()
    expect(pedido.cookie).toBeUndefined()
  }
  // Con imágenes, el detalle sigue sin desbordar a 360px y pasa axe.
  await page.setViewportSize({ width: 360, height: 900 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0)
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
})

test('con Data Dragon caído se ve "Campeón {id}" y la pantalla funciona', async ({ page }) => {
  await simularApi(page)
  await simularDataDragon(page, false)
  await page.goto('/partida/LA2_1?jugador=Jugador%20Uno-LAS&vista=rasgos')

  await expect(page.getByText('Desglose de la Nota')).toBeVisible()
  await expect(page.getByRole('img', { name: 'Campeón 101', exact: true })).toBeVisible()
  await expect(page.locator('img')).toHaveCount(0)
})
