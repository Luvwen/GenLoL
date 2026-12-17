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

test('el Perfil carga el historial y "Ver Partida", en la fila desplegada, abre el detalle en otra pestaña', async ({ page }) => {
  await simularApi(page)
  await page.goto('/perfil/la2/Jugador%20Uno-LAS')

  await expect(page.getByRole('heading', { name: 'Jugador Uno#LAS' })).toBeVisible()
  await expect(page.locator('.historial > li')).toHaveCount(4)
  await expect(page.getByText('Sin Nota')).toBeVisible()

  await page.locator('.fila-partida').first().click()
  // Abre la Partida en otra pestaña del navegador (KAN-84) y el Perfil queda como estaba.
  const [nueva] = await Promise.all([page.waitForEvent('popup'), page.getByRole('link', { name: /^Ver Partida/ }).click()])
  await expect(nueva).toHaveURL(/\/partida\/LA2_1\?jugador=Jugador%20Uno-LAS$/)
  await expect(page).toHaveURL(/\/perfil\/la2\/Jugador%20Uno-LAS$/)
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

test('el encabezado muestra rangos, ícono de reemplazo y nivel (sin forma, KAN-48), y pasa axe a 360 y 1440', async ({ page }) => {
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
      },
    }),
  )

  for (const ancho of [360, 1440]) {
    await page.setViewportSize({ width: ancho, height: 900 })
    await page.goto('/perfil/la2/Jugador%20Uno-LAS')
    const rangos = page.getByRole('list', { name: 'Rangos' })
    await expect(rangos.getByRole('listitem')).toHaveText(['Solo/Duo Retador 1450 LP', 'Flex Sin rango', '2026-S2 Solo/Duo Gran Maestro'])
    await expect(page.locator('.encabezado-perfil .forma')).toHaveCount(0)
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
      },
    }),
  )
  await page.route('**/perfiles/la2/*/lp?**', (r) => {
    const cola = new URL(r.request().url()).searchParams.get('cola')
    const serie =
      cola === '440'
        ? [{ fecha: '2026-12-01T00:00:00Z', tier: 'SILVER', division: 'II', lp: 15 }]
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
            campeones: [
              {
                campeonId: 103,
                partidas: 2,
                victorias: 1,
                winrate: 50,
                kda: 3.2,
                notaPromedio: 6.5,
                asesinatosPromedio: 7.1,
                muertesPromedio: 4.2,
                asistenciasPromedio: 8,
                csPromedio: 152,
                csPorMinuto: 6.8,
              },
              {
                campeonId: 62,
                partidas: 1,
                victorias: 1,
                winrate: 100,
                kda: 6,
                notaPromedio: 9.2,
                asesinatosPromedio: 10,
                muertesPromedio: 2,
                asistenciasPromedio: 2,
                csPromedio: 210,
                csPorMinuto: 7.5,
              },
            ],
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
    // Tarjeta de rango (KAN-56): emblema oficial servido desde el propio sitio, Flex sin rango.
    const filasRango = lateral.locator('.tarjeta-rango__fila')
    await expect(filasRango.nth(0)).toContainText('Oro I')
    await expect(filasRango.nth(0)).toContainText('60 % de victorias')
    await expect(filasRango.nth(1)).toContainText('Sin rango')
    const emblema = lateral.getByRole('img', { name: 'Emblema de Oro' })
    await expect(emblema).toBeVisible()
    expect(await emblema.evaluate((img: HTMLImageElement) => img.complete && img.naturalWidth > 0)).toBe(true)
    await expect(lateral.getByText('Compa#LAS')).toBeVisible()
    // Campeones (KAN-57): CS y K/D/A por Partida, separador entre filas y borde de excelencia con Nota ≥ 9.
    const filasCampeon = lateral.locator('a.fila-campeon')
    await expect(filasCampeon.nth(0)).toContainText('152 CS (6,8/min)')
    await expect(filasCampeon.nth(0)).toContainText('7,1/4,2/8,0')
    await expect(filasCampeon.nth(0)).not.toHaveClass(/borde-excelencia/)
    await expect(filasCampeon.nth(1)).toHaveClass(/borde-excelencia/)
    const separador = await lateral.locator('.lista-lateral--campeones > li').nth(1).evaluate((e) => getComputedStyle(e).borderTopWidth)
    expect(separador).toBe('1px')
    await expect(page.locator('.historial > li')).toHaveCount(2)

    const columnas = await page.locator('.perfil__cuerpo').evaluate((e) => getComputedStyle(e).gridTemplateColumns.split(' ').length)
    expect(columnas, `columnas a ${ancho}px`).toBe(ancho >= 960 ? 2 : 1)
    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde, `desborde a ${ancho}px`).toBeLessThanOrEqual(0)
    const { default: AxeBuilder } = await import('@axe-core/playwright')
    expect((await new AxeBuilder({ page }).analyze()).violations, `axe a ${ancho}px`).toEqual([])

    await lateral.getByRole('button', { name: 'Flex' }).click()
    // Un solo registro de LP: un punto con el LP actual (KAN-56).
    await expect(lateral.getByRole('figure')).toContainText('Pico: Plata II 15 LP')
    await expect(lateral.getByText('Todavía no hay partidas en esta cola esta temporada.')).toBeVisible()
    await lateral.getByRole('button', { name: 'Solo/Duo' }).click()
    await expect(lateral.getByRole('figure')).toBeVisible()
  }

  await columnaLateral(page).getByRole('link').filter({ hasText: '2 partidas' }).click()
  await expect(page).toHaveURL(/\/perfil\/la2\/Jugador%20Uno-LAS\/personaje\/103$/)
})

/** Fila v2 completa (KAN-46): equipamiento, métricas y los 10 jugadores con un duo. */
const filaV2 = (n: number, cambios: Record<string, unknown> = {}) =>
  fila(`LA2_${n}`, {
    gano: n % 2 === 0,
    items: [3089, null, 3020, null, null, null, 3340],
    hechizo1: 4,
    hechizo2: 14,
    runaPrincipal: 8112,
    estiloSecundario: 8300,
    nivelCampeon: 16,
    csPorMinuto: 7.4,
    kp: 61.5,
    dano: 24510,
    participantes: Array.from({ length: 10 }, (_, i) => ({
      campeonId: 100 + i,
      equipo: i < 5 ? 100 : 200,
      nombre: i === 0 ? 'Jugador Uno' : `J${i}`,
      etiqueta: 'LAS',
      duo: i < 2,
    })),
    ...cambios,
  })

test('historial v2: pestaña de cola, filtro de rol, scroll que suma 20 filas y resumen que cambia; axe a 1440 y 360', async ({ page }) => {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => r.abort())
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  const lote = (desde: number, n: number) => Array.from({ length: n }, (_, i) => filaV2(desde + i))
  await page.route('**/perfiles/la2/**', (r) =>
    r.fulfill({
      json: {
        nombre: 'Jugador Uno',
        etiqueta: 'LAS',
        region: 'la2',
        ultimaActualizacion: null,
        proximaActualizacion: null,
        historial: { items: lote(1, 20), pagina: 0, tamano: 20, hayMas: true },
      },
    }),
  )
  const pedidos: string[] = []
  await page.route('**/perfiles/la2/*/partidas?**', (r) => {
    const p = new URL(r.request().url()).searchParams
    pedidos.push(p.toString())
    const flex = { cola: { id: 440, nombre: 'Clasificatoria Flex', evaluable: true } }
    if (p.get('cola') === '440' && p.get('rol') === 'UTILITY') return r.fulfill({ json: { items: [], pagina: 0, tamano: 20, hayMas: false } })
    if (p.get('cola') === '440') return r.fulfill({ json: { items: [filaV2(500, flex), filaV2(501, flex)], pagina: 0, tamano: 20, hayMas: false } })
    const pagina = Number(p.get('pagina'))
    return r.fulfill({ json: { items: lote(1 + pagina * 20, 20), pagina, tamano: 20, hayMas: pagina < 2 } })
  })
  await page.route('**/perfiles/la2/*/lp?**', (r) => r.fulfill({ json: [] }))
  await page.route('**/perfiles/la2/*/resumen?**', (r) => r.fulfill({ json: { campeones: [], jugasteCon: [] } }))

  for (const ancho of [1440, 360]) {
    pedidos.length = 0
    await page.setViewportSize({ width: ancho, height: 900 })
    await page.goto('/perfil/la2/Jugador%20Uno-LAS')
    const resumen = page.getByRole('region', { name: /Resumen de las/ })
    await expect(page.getByRole('heading', { name: 'Resumen de las 20 Partidas' })).toBeVisible()
    await expect(page.locator('.historial > li')).toHaveCount(20)
    // Los 10 jugadores se ven solo en escritorio (KAN-59): en móvil quedan en el detalle.
    const jugadores = page.locator('.historial > li').first().locator('.equipos-mini')
    if (ancho > 360) await expect(jugadores.locator('.mini--duo')).toHaveCount(2)
    else await expect(jugadores).toBeHidden()

    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde, `desborde a ${ancho}px`).toBeLessThanOrEqual(0)
    const { default: AxeBuilder } = await import('@axe-core/playwright')
    expect((await new AxeBuilder({ page }).analyze()).violations, `axe a ${ancho}px`).toEqual([])

    // Scroll hasta el final: se suman 20 debajo y el resumen se recalcula.
    await page.locator('.historial__fin').scrollIntoViewIfNeeded()
    await expect(page.locator('.historial > li')).toHaveCount(40)
    await expect(page.getByRole('heading', { name: 'Resumen de las 40 Partidas' })).toBeVisible()
    await expect(resumen).toContainText('20 V · 20 D')
    expect(pedidos.filter((q) => q.startsWith('pagina=1&'))).toHaveLength(1)

    // Pestaña Flex con el teclado y rol Soporte: combinados, reinician la lista.
    await page.getByRole('tab', { name: 'Todas' }).focus()
    await page.keyboard.press('ArrowRight')
    await page.keyboard.press('ArrowRight')
    await expect(page.getByRole('tab', { name: 'Flex' })).toHaveAttribute('aria-selected', 'true')
    await expect(page.locator('.historial > li')).toHaveCount(2)
    await expect(page.getByRole('heading', { name: 'Resumen de las 2 Partidas' })).toBeVisible()
    await expect(page).toHaveURL(/cola=440/)
    await page.getByRole('combobox', { name: 'Rol' }).selectOption('UTILITY')
    await expect(page.getByText('No hay Partidas con estos filtros.')).toBeVisible()
    expect((await new AxeBuilder({ page }).analyze()).violations, `axe vacío a ${ancho}px`).toEqual([])
  }
})

const columnaLateral = (page: Page) => page.getByRole('complementary', { name: 'Resumen del Perfil' })


// PNG de 1×1 para las imágenes de campeones.
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=', 'base64')
const CATALOGO: [number, string, string][] = [
  [103, 'Ahri', 'Ahri'], [84, 'Akali', 'Akali'], [12, 'Alistar', 'Alistar'], [32, 'Amumu', 'Amumu'], [1, 'Annie', 'Annie'],
  [22, 'Ashe', 'Ashe'], [53, 'Blitzcrank', 'Blitzcrank'], [63, 'Brand', 'Brand'], [51, 'Caitlyn', 'Caitlyn'],
  [31, 'Chogath', "Cho'Gath"], [36, 'DrMundo', 'Dr. Mundo'], [81, 'Ezreal', 'Ezreal'], [9, 'Fiddlesticks', 'Fiddlesticks'],
  [86, 'Garen', 'Garen'], [145, 'Kaisa', "Kai'Sa"], [10, 'Kayle', 'Kayle'], [64, 'LeeSin', 'Lee Sin'], [99, 'Lux', 'Lux'],
  [21, 'MissFortune', 'Miss Fortune'], [20, 'Nunu', 'Nunu & Willump'], [161, 'Velkoz', "Vel'Koz"], [62, 'MonkeyKing', 'Wukong'],
  [157, 'Yasuo', 'Yasuo'], [238, 'Zed', 'Zed'],
]

test('filtro de campeón buscable: top 5 de la cola, búsqueda sin tildes, teclado y axe con la lista abierta a 360 y 1440 (KAN-58)', async ({ page }) => {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => {
    const url = r.request().url()
    if (url.endsWith('/api/versions.json')) return r.fulfill({ json: ['26.23.1'] })
    if (url.endsWith('/champion.json'))
      return r.fulfill({ json: { data: Object.fromEntries(CATALOGO.map(([key, id, name]) => [id, { key: String(key), id, name }])) } })
    if (url.endsWith('.json')) return r.fulfill({ status: 404 })
    return r.fulfill({ body: PNG, contentType: 'image/png' })
  })
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  const items = [103, 64, 145, 1, 22, 51, 84].map((c, i) => filaV2(i + 1, { campeonId: c }))
  await page.route('**/perfiles/la2/**', (r) =>
    r.fulfill({
      json: {
        nombre: 'Jugador Uno',
        etiqueta: 'LAS',
        region: 'la2',
        ultimaActualizacion: null,
        proximaActualizacion: null,
        historial: { items, pagina: 0, tamano: 20, hayMas: false },
      },
    }),
  )
  await page.route('**/perfiles/la2/*/partidas?**', (r) => {
    const campeon = Number(new URL(r.request().url()).searchParams.get('campeon'))
    return r.fulfill({ json: { items: campeon ? items.filter((p) => p.campeonId === campeon) : items, pagina: 0, tamano: 20, hayMas: false } })
  })
  await page.route('**/perfiles/la2/*/lp?**', (r) => r.fulfill({ json: [] }))
  await page.route(/\/perfiles\/la2\/[^/]+\/resumen(\?.*)?$/, (r) =>
    r.fulfill({ json: { campeones: [64, 103, 1, 22, 51, 84].map((campeonId) => ({ campeonId })), jugasteCon: [] } }),
  )

  for (const ancho of [1440, 360]) {
    await page.setViewportSize({ width: ancho, height: 900 })
    await page.goto('/perfil/la2/Jugador%20Uno-LAS')
    await expect(page.getByRole('heading', { name: 'Resumen de las 7 Partidas' })).toBeVisible()
    // % de victorias con el color de la escala: 3 de 7 = 43 % → nivel 2. V y D usan colores fijos (KAN-85).
    await expect(page.locator('.resumen-historial dd').nth(1)).toHaveClass(/nivel-2/)
    await expect(page.locator('.resumen-historial__vd .nivel-8')).toBeVisible()
    await expect(page.locator('.resumen-historial__vd .nivel-1')).toBeVisible()

    const campo = page.getByRole('combobox', { name: 'Campeón' })
    await campo.click()
    const lista = page.getByRole('listbox')
    await expect(lista.getByRole('group', { name: 'Más jugados' }).getByRole('option')).toHaveText(['Lee Sin', 'Ahri', 'Annie', 'Ashe', 'Caitlyn'])
    await expect(lista.getByRole('option')).toHaveCount(CATALOGO.length + 1)
    // La lista desborda y tiene su propio scroll.
    expect(await lista.evaluate((el) => el.scrollHeight > el.clientHeight)).toBe(true)

    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde, `desborde a ${ancho}px`).toBeLessThanOrEqual(0)
    const { default: AxeBuilder } = await import('@axe-core/playwright')
    expect((await new AxeBuilder({ page }).analyze()).violations, `axe con la lista abierta a ${ancho}px`).toEqual([])

    await campo.fill('zzz')
    await expect(lista).toContainText('Ningún campeón coincide con la búsqueda.')

    await campo.fill('kai')
    await expect(lista.getByRole('option')).toHaveText(["Kai'Sa"])
    await page.keyboard.press('ArrowDown')
    await page.keyboard.press('ArrowUp')
    await page.keyboard.press('Enter')
    await expect(page).toHaveURL(/campeon=145$/)
    await expect(campo).toHaveValue("Kai'Sa")
    await expect(page.locator('.historial > li')).toHaveCount(1)
  }
})

test('tarjetas del historial cerradas: tinte por resultado, glow y excelencia; ~96 px de 1440 a 1920 y ~150 px a 360; axe (KAN-59, KAN-68)', async ({ page }) => {
  const violacionesCsp: string[] = []
  await page.exposeFunction('reportarCsp', (v: string) => violacionesCsp.push(v))
  await page.addInitScript(() => {
    document.addEventListener('securitypolicyviolation', (e) => (window as unknown as { reportarCsp: (v: string) => void }).reportarCsp(e.violatedDirective))
  })
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => r.abort())
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  const items = [
    filaV2(2, { nota: 7.2 }),
    filaV2(3, { nota: 5.1, marcada: true, dano: 124510 }),
    filaV2(4, { nota: 8.6 }),
    filaV2(6, { nota: 9.7, puesto: 1 }),
    // Como en la API: si el jugador abandonó, la Partida siempre viene marcada.
    filaV2(7, { estado: 'ABANDONO', nota: 9.8, puesto: 10, marcada: true }),
    // Peor caso de contraste: Nota de nivel 1 sobre el tinte de derrota.
    filaV2(9, { nota: 2.4, puesto: 10 }),
    // La Nota más ancha junto a la marca.
    filaV2(10, { nota: 10, puesto: 1, marcada: true }),
  ]
  await page.route('**/perfiles/la2/**', (r) =>
    r.fulfill({
      json: {
        nombre: 'Jugador Uno',
        etiqueta: 'LAS',
        region: 'la2',
        ultimaActualizacion: null,
        proximaActualizacion: null,
        historial: { items, pagina: 0, tamano: 20, hayMas: false },
      },
    }),
  )
  await page.route('**/perfiles/la2/*/lp?**', (r) => r.fulfill({ json: [] }))
  await page.route(/\/perfiles\/la2\/[^/]+\/resumen(\?.*)?$/, (r) => r.fulfill({ json: { campeones: [], jugasteCon: [] } }))

  for (const [ancho, alto] of [
    [1440, 96],
    // 1920 × 1080 con escala de 125 % y al 100 %: las métricas van en tres líneas. A 1536 el historial
    // mide ~837 px, apenas sobre el umbral de 52rem: es el caso más justo para que entren sin pisar la Nota.
    [1536, 96],
    [1920, 96],
    // Justo sobre el umbral de 52rem (historial de ~832 px): el caso más justo para la columna CS/min · Daño.
    [1531, 96],
    [360, 150],
  ]) {
    await page.setViewportSize({ width: ancho, height: 900 })
    await page.goto('/perfil/la2/Jugador%20Uno-LAS')
    const filas = page.locator('.historial > li')
    await expect(filas).toHaveCount(7)

    const medidas = await filas.evaluateAll((lis) => lis.map((li) => Math.round(li.getBoundingClientRect().height)))
    for (const h of medidas) expect(Math.abs(h - alto), `alto ${h} a ${ancho}px`).toBeLessThanOrEqual(4)

    // Nada se encima: el contenido entra en la fila y no llega a los jugadores, el enlace ni la flecha.
    const encimados = () => filas.evaluateAll((lis) =>
      lis.flatMap((li, i) => {
        const partes = ['.fila-partida__juego > *', '.fila-partida__build > *', '.fila-partida__metricas dt', '.fila-partida__metricas dd', '.fila-partida__nota > *', '.mini', '.historial__personaje', '.historial__flecha']
          .flatMap((s) => [...li.querySelectorAll(s)].map((e) => ({ s, r: e.getBoundingClientRect() })))
          .filter(({ r }) => r.width > 1)
        return partes.flatMap((a, j) =>
          partes
            .slice(j + 1)
            .filter((b) => a.r.left < b.r.right - 1 && b.r.left < a.r.right - 1 && a.r.top < b.r.bottom - 1 && b.r.top < a.r.bottom - 1)
            .map((b) => `${i}: ${a.s} con ${b.s}`),
        )
      }),
    )
    expect(await encimados(), `elementos encimados a ${ancho}px`).toEqual([])
    // 1 px más que --espacio-2 (8 px) entre cards (KAN-104).
    const huecos = await filas.evaluateAll((lis) => lis.slice(1).map((li, i) => li.getBoundingClientRect().top - lis[i].getBoundingClientRect().bottom))
    for (const h of huecos) expect(h, `hueco entre cards a ${ancho}px`).toBeCloseTo(9, 0)

    if (ancho >= 1531) {
      // Historial ancho (KAN-104): CS/min y Daño son una columna propia, a la derecha de K/D/A · Ratio · KP,
      // y queda el mismo espacio entre esa columna, la Nota y el borde de la fila (los jugadores).
      const medidas = await filas.evaluateAll((lis) =>
        lis.map((li) => {
          const caja = (s: string) => li.querySelector(s)!.getBoundingClientRect()
          const a = caja('.fila-partida__grupo')
          const b = caja('.fila-partida__grupo--secundario')
          const nota = caja('.fila-partida__nota')
          const fila = caja('.fila-partida')
          const linea = (s: string) => Math.round(caja(s).top)
          return {
            separadas: b.left > a.right,
            huecos: [b.left - a.right, nota.left - b.right, fila.right - nota.right],
            // Daño en la línea de KP; CS/min 10 px más arriba que Ratio.
            dano: linea('.fila-partida__metrica--dano dd') - linea('.fila-partida__metrica--kp dd'),
            cs: linea('.fila-partida__metrica--ratio dd') - linea('.fila-partida__metrica--cs dd'),
          }
        }),
      )
      for (const m of medidas) {
        expect(m.separadas, `columna CS/min · Daño propia a ${ancho}px`).toBe(true)
        expect(Math.max(...m.huecos) - Math.min(...m.huecos), `columna equidistante a ${ancho}px (${m.huecos.join(', ')})`).toBeLessThanOrEqual(1)
        expect(Math.abs(m.dano), `Daño en la línea de KP a ${ancho}px`).toBeLessThanOrEqual(1)
        expect(Math.abs(m.cs - 10), `CS/min 10 px sobre Ratio a ${ancho}px`).toBeLessThanOrEqual(1)
      }
    } else {
      // Más angosto, como antes: una métrica por línea (2 columnas) o dos líneas en móvil (3 columnas).
      const columnasMetricas = await filas.nth(0).locator('.fila-partida__metricas').evaluate((dl) => getComputedStyle(dl).gridTemplateColumns.split(' ').length)
      expect(columnasMetricas, `columnas de métricas a ${ancho}px`).toBe(ancho > 360 ? 2 : 3)
      const orden = await filas.nth(0).locator('.fila-partida__metricas dt:not(.solo-lector)').evaluateAll((dts) =>
        dts.toSorted((x, y) => x.getBoundingClientRect().top - y.getBoundingClientRect().top || x.getBoundingClientRect().left - y.getBoundingClientRect().left).map((d) => d.textContent),
      )
      expect(orden, `orden de las métricas a ${ancho}px`).toEqual(['Ratio KDA', 'CS/min', 'KP', 'Daño'])
    }
    // Fila de 1440: Nota y Puesto centrados en el espacio entre las métricas y los jugadores, no pegados a los retratos.
    if (ancho > 360 && ancho < 1531) {
      const desvios = await filas.evaluateAll((lis) =>
        lis.map((li) => {
          const caja = (s: string) => li.querySelector(s)!.getBoundingClientRect()
          const metricas = caja('.fila-partida__metricas')
          const fila = caja('.fila-partida')
          const nota = caja('.fila-partida .calificacion')
          // La columna de la Nota va del borde de las métricas al de la fila, con el mismo hueco a cada lado.
          return Math.abs(nota.left + nota.width / 2 - (metricas.right + fila.right) / 2)
        }),
      )
      for (const d of desvios) expect(d, `Nota centrada a ${ancho}px`).toBeLessThanOrEqual(2)
    }
    // En inglés los textos son más largos ("Left the game", "KDA ratio").
    await page.getByRole('button', { name: 'EN · English' }).click()
    await expect(filas.nth(4)).toContainText('Left the game')
    expect(await encimados(), `elementos encimados en inglés a ${ancho}px`).toEqual([])
    await page.getByRole('button', { name: 'ES · Español' }).click()

    const fondo = (i: number) => filas.nth(i).evaluate((li) => getComputedStyle(li).backgroundColor)
    expect(await fondo(0)).not.toBe(await fondo(1))
    await expect(filas.nth(2)).toHaveClass(/historial__item--glow/)
    await expect(filas.nth(3)).toHaveClass(/borde-excelencia/)
    await expect(filas.nth(4)).not.toHaveClass(/glow|excelencia/)
    await expect(filas.nth(0).getByRole('group', { name: 'Jugadores de la Partida' })).toBeVisible({ visible: ancho > 360 })

    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde, `desborde a ${ancho}px`).toBeLessThanOrEqual(0)
    // "Tu estilo con…" no se corta: el enlace entra y el nombre no lleva "…" (KAN-95).
    const personaje = filas.nth(0).locator('.historial__personaje')
    expect(await personaje.evaluate((a) => a.scrollWidth <= a.clientWidth), `enlace recortado a ${ancho}px`).toBe(true)
    const nombre = personaje.locator('.campeon__nombre')
    expect(await nombre.evaluate((n) => getComputedStyle(n).textOverflow)).not.toBe('ellipsis')
    expect(await nombre.evaluate((n) => n.scrollWidth <= n.clientWidth), `nombre recortado a ${ancho}px`).toBe(true)
    await expect(personaje).toHaveAccessibleName('Tu estilo con Campeón 103')
    const { default: AxeBuilder } = await import('@axe-core/playwright')
    expect((await new AxeBuilder({ page }).analyze()).violations, `axe a ${ancho}px`).toEqual([])

    // Hover leve: no cambia el alto ni rompe el contraste.
    await filas.nth(3).hover()
    expect(Math.round((await filas.nth(3).boundingBox())!.height)).toBe(medidas[3])
    await filas.nth(0).hover()
    expect(Math.round((await filas.nth(0).boundingBox())!.height)).toBe(medidas[0])
    expect((await new AxeBuilder({ page }).include('.historial').analyze()).violations, `axe con hover a ${ancho}px`).toEqual([])
  }

  expect(violacionesCsp).toEqual([])

  // Con reduced-motion, el borde de excelencia queda quieto.
  await page.emulateMedia({ reducedMotion: 'reduce' })
  expect(await page.locator('.historial > li').nth(3).evaluate((li) => getComputedStyle(li).animationName)).toBe('none')
  await page.emulateMedia({ reducedMotion: 'no-preference' })
  expect(await page.locator('.historial > li').nth(3).evaluate((li) => getComputedStyle(li).animationName)).toBe('girar-excelencia')

  await page.locator('.historial > li').first().getByRole('link', { name: /Tu estilo con/ }).click()
  await expect(page).toHaveURL(/\/personaje\/103$/)
})

/** Detalle mínimo de una Partida para las filas desplegadas. */
const detalle = (id: string) => ({
  id,
  cola: { id: 420, nombre: 'Clasificatoria Solo/Dúo', evaluable: true },
  inicio: '2026-12-01T20:00:00Z',
  duracionSegundos: 1835,
  versionJuego: '26.23.1',
  remake: false,
  marcada: false,
  versionFormula: 'v2',
  participantes: Array.from({ length: 10 }, (_, i) => ({
    nombre: i === 0 ? 'Jugador Uno' : `Un nombre largo ${i}`,
    etiqueta: 'LAS',
    equipo: i < 5 ? 100 : 200,
    rol: 'MIDDLE',
    campeonId: 100 + i,
    gano: i < 5,
    abandono: false,
    asesinatos: 12,
    muertes: 10,
    asistencias: 17,
    cs: 210,
    oro: 11000,
    danoCampeones: 24510 + i * 1000,
    puntajeVision: 20,
    danoObjetivos: 5000,
    nota: 9.7 - i * 0.5,
    puesto: i + 1,
    estado: 'EVALUADA',
    desglose: [{ metrica: 'KDA', valor: 9.5, referencia: 3.2 }],
    rasgos: { estado: 'SIN_DATOS', fortalezas: [], puntosDebiles: [] },
    items: [3089, null, 3020, null, null, null, 3340],
    hechizo1: 4,
    hechizo2: 14,
    runaPrincipal: 8112,
    estiloSecundario: 8300,
    nivelCampeon: 16,
    build: {
      estiloPrincipal: 8100,
      runasPrincipales: [8112, 8139, 8138, 8135],
      runasSecundarias: [8304, 8345],
      fragmentos: [5008, 5010, 5013],
      compras: [60, 300, 600, 900, 1200, 1500].flatMap((segundo) => [
        { segundo, itemId: 1001, venta: false },
        { segundo: segundo + 2, itemId: 3089, venta: segundo === 1500 },
      ]),
      habilidades: [1, 3, 2, 1, 1, 4, 1, 3, 1, 3, 4, 3, 3, 2, 2, 4, 2, 2],
    },
  })),
})

for (const ancho of [1440, 360]) {
  test(`filas desplegables a ${ancho}px: click y teclado, dos abiertas, un pedido por Partida, sin desborde, CSP ni axe (KAN-68)`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    const violacionesCsp: string[] = []
    page.on('console', (m) => {
      if (/Content Security Policy/i.test(m.text())) violacionesCsp.push(m.text())
    })
    await simularApi(page)
    const pedidos: string[] = []
    await page.route('**/partidas/LA2_*', (r) => {
      const id = new URL(r.request().url()).pathname.split('/').pop()!
      pedidos.push(id)
      return r.fulfill({ json: detalle(id) })
    })
    await page.goto('/perfil/la2/Jugador%20Uno-LAS')
    const filas = page.locator('.historial > li')
    const flecha = (i: number) => filas.nth(i).getByRole('button', { name: /^Detalle de la Partida/ })

    await filas.nth(0).locator('.fila-partida__kda').click()
    await expect(flecha(0)).toHaveAttribute('aria-expanded', 'true')
    await flecha(1).focus()
    await page.keyboard.press('Enter')
    await expect(page.locator('.participante')).toHaveCount(20)
    await expect(filas.nth(0).getByRole('tab', { name: 'Resumen' })).toHaveAttribute('aria-selected', 'true')

    const repetidos = await page.evaluate(() => {
      const ids = [...document.querySelectorAll('[id]')].map((e) => e.id)
      return ids.filter((id, i) => ids.indexOf(id) !== i)
    })
    expect(repetidos).toEqual([])
    // Se mide el detalle en reposo, con la animación "desplegar" terminada (KAN-96).
    await page.evaluate(() => Promise.all(document.getAnimations().filter((a) => a.effect?.getComputedTiming().iterations !== Infinity).map((a) => a.finished)))
    const sinDesborde = () => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
    expect(await sinDesborde()).toBeLessThanOrEqual(0)
    // Nada del detalle se sale de su fila.
    expect(await filas.nth(0).evaluate((li) => [...li.querySelectorAll('.historial__detalle *:not(.solo-lector)')].filter((e) => e.getBoundingClientRect().right > li.getBoundingClientRect().right).length)).toBe(0)
    const { default: AxeBuilder } = await import('@axe-core/playwright')
    const axe = async () => (await new AxeBuilder({ page }).analyze()).violations
    expect(await axe(), 'axe en Resumen').toEqual([])

    await filas.nth(0).getByRole('tab', { name: 'Nota y rasgos' }).click()
    await expect(filas.nth(0).getByRole('group', { name: 'Jugador Uno#LAS' })).toBeVisible()
    await expect(filas.nth(1).getByRole('tab', { name: 'Resumen' })).toHaveAttribute('aria-selected', 'true')
    expect(await sinDesborde()).toBeLessThanOrEqual(0)
    expect(await axe(), 'axe en Nota y rasgos').toEqual([])

    // Build (KAN-70) en las dos filas a la vez: mismo contenido que en la página, sin ids repetidos.
    for (const i of [0, 1]) await filas.nth(i).getByRole('tab', { name: 'Build' }).click()
    await filas.nth(0).getByRole('button', { name: /Un nombre largo 7#LAS/ }).click()
    await expect(filas.nth(0).getByRole('group', { name: 'Un nombre largo 7#LAS' }).getByRole('table')).toBeVisible()
    await expect(filas.nth(1).getByRole('group', { name: 'Jugador Uno#LAS' })).toBeVisible()
    expect(await sinDesborde()).toBeLessThanOrEqual(0)
    expect(await page.evaluate(() => {
      const ids = [...document.querySelectorAll('[id]')].map((e) => e.id)
      return ids.filter((id, i) => ids.indexOf(id) !== i)
    })).toEqual([])
    expect(await axe(), 'axe en Build').toEqual([])
    await filas.nth(0).getByRole('tab', { name: 'Nota y rasgos' }).click()
    await expect(filas.nth(0).getByRole('group', { name: 'Un nombre largo 7#LAS' })).toBeVisible()

    await flecha(0).click()
    await expect(filas.nth(0).locator('.historial__detalle')).toBeHidden()
    await flecha(0).click()
    await expect(filas.nth(0).getByRole('tab', { name: 'Nota y rasgos' })).toHaveAttribute('aria-selected', 'true')
    expect(pedidos.toSorted()).toEqual(['LA2_1', 'LA2_2'])
    expect(violacionesCsp).toEqual([])

    await page.emulateMedia({ reducedMotion: 'reduce' })
    expect(await filas.nth(0).locator('.historial__detalle').evaluate((e) => getComputedStyle(e).animationName)).toBe('none')
    expect(await flecha(0).locator('svg').evaluate((e) => getComputedStyle(e).transitionProperty)).toBe('none')
  })
}
