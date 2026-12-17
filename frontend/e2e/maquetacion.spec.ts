import { expect, test, type Page } from '@playwright/test'

test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

// KAN-95: alineación y espaciados del Perfil con nombres largos, sin textos cortados con "…".

// PNG de 1×1 para las imágenes de campeones.
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=', 'base64')
const CATALOGO: [number, string, string][] = [
  [136, 'AurelionSol', 'Aurelion Sol'],
  [20, 'Nunu', 'Nunu & Willump'],
  [103, 'Ahri', 'Ahri'],
  [161, 'Velkoz', "Vel'Koz"],
]

const resumenCampeon = (campeonId: number, cambios: Record<string, unknown> = {}) => ({
  campeonId,
  partidas: 12,
  victorias: 7,
  winrate: 58.3,
  kda: 3.45,
  notaPromedio: 6.9,
  asesinatosPromedio: 7.1,
  muertesPromedio: 4.2,
  asistenciasPromedio: 8,
  csPromedio: 152,
  csPorMinuto: 6.8,
  ...cambios,
})

const partida = (n: number, campeonId: number, cambios: Record<string, unknown> = {}) => ({
  id: `LA2_${n}`,
  cola: { id: 420, nombre: 'Clasificatoria Solo/Dúo', evaluable: true },
  inicio: '2026-12-01T20:00:00Z',
  duracionSegundos: 1102,
  campeonId,
  rol: 'JUNGLE',
  gano: n % 2 === 0,
  asesinatos: 8,
  muertes: 2,
  asistencias: 11,
  nota: 7.85,
  puesto: 2,
  estado: 'EVALUADA',
  marcada: false,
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

async function simularApi(page: Page) {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => {
    const url = r.request().url()
    if (url.endsWith('/api/versions.json')) return r.fulfill({ json: ['26.23.1'] })
    if (url.endsWith('/champion.json'))
      return r.fulfill({ json: { data: Object.fromEntries(CATALOGO.map(([key, id, name]) => [id, { key: String(key), id, name }])) } })
    if (url.endsWith('.json')) return r.fulfill({ status: 404 })
    return r.fulfill({ body: PNG, contentType: 'image/png' })
  })
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  const items = [
    partida(1, 136, { gano: false }),
    partida(2, 20),
    partida(3, 103, { gano: false, nota: 9.4, puesto: 1 }),
    partida(4, 161),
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
  await page.route(/\/perfiles\/la2\/[^/]+\/resumen(\?.*)?$/, (r) =>
    r.fulfill({
      json: {
        campeones: [
          resumenCampeon(136),
          resumenCampeon(20, { partidas: 1, winrate: 100, kda: 12.5, notaPromedio: 9.4, asesinatosPromedio: 10.5, muertesPromedio: 0.8, asistenciasPromedio: 12.2 }),
          resumenCampeon(103, { partidas: 128, winrate: 100, kda: 10.25, notaPromedio: null, csPromedio: 1520, csPorMinuto: 16.8 }),
        ],
        jugasteCon: [],
      },
    }),
  )
}

const ANCHOS = [360, 1024, 1440]

for (const ancho of ANCHOS) {
  test.describe(`a ${ancho}px`, () => {
    test.beforeEach(async ({ page }) => {
      await simularApi(page)
      await page.setViewportSize({ width: ancho, height: 900 })
      await page.goto('/perfil/la2/Jugador%20Uno-LAS')
      await expect(page.locator('.historial > li')).toHaveCount(4)
      await expect(page.locator('a.fila-campeon')).toHaveCount(3)
      await expect(page.locator('.historial__personaje .campeon__nombre').first()).toHaveText('Aurelion Sol')
    })

    test('campeones: KDA, WR y nota alineados entre filas y en la misma línea', async ({ page }) => {
      const celdas = await page.locator('a.fila-campeon').evaluateAll((filas) =>
        filas.map((f) =>
          [...f.children].slice(1).map((c) => {
            const caja = c.getBoundingClientRect()
            const valor = c.firstElementChild!.getBoundingClientRect()
            return { derecha: caja.right, valorArriba: valor.top }
          }),
        ),
      )
      expect(celdas[0]).toHaveLength(3)
      for (const fila of celdas) {
        for (let i = 0; i < 3; i++) {
          expect(Math.abs(fila[i].derecha - celdas[0][i].derecha), `borde derecho de la celda ${i + 2}`).toBeLessThanOrEqual(1)
          expect(Math.abs(fila[i].valorArriba - fila[0].valorArriba), `valor de la celda ${i + 2} en la misma línea`).toBeLessThanOrEqual(2)
        }
      }
    })

    test('campeones: encabezado Campeón, K/D/A, W/L y Nota alineado con sus columnas (KAN-104)', async ({ page }) => {
      const encabezado = page.locator('.fila-campeon--encabezado')
      await expect(encabezado).toHaveText(['CampeónK/D/AW/LNota'])
      const medidas = await page.locator('.lista-lateral--campeones').evaluate((ol) => {
        const celdas = (s: string) => [...ol.querySelector(s)!.children].map((c) => c.getBoundingClientRect())
        const textos = [...ol.querySelectorAll('.fila-campeon--encabezado > *')].map((c) => {
          const rango = document.createRange()
          rango.selectNodeContents(c)
          return rango.getBoundingClientRect()
        })
        const valores = [...ol.querySelector('a.fila-campeon')!.children].slice(1).map((c) => c.firstElementChild!.getBoundingClientRect())
        return { encabezado: celdas('.fila-campeon--encabezado'), fila: celdas('a.fila-campeon'), textos, valores, nombre: ol.querySelector('a.fila-campeon .fila-campeon__nombre')!.getBoundingClientRect() }
      })
      // Mismas columnas que las filas: la del nombre con los mismos bordes; las de números (celdas de 0 px,
      // para que el título no ensanche la columna) en el centro de la columna.
      expect(Math.abs(medidas.encabezado[0].left - medidas.fila[0].left), 'columna 1: borde izquierdo').toBeLessThanOrEqual(1)
      expect(Math.abs(medidas.encabezado[0].right - medidas.fila[0].right), 'columna 1: borde derecho').toBeLessThanOrEqual(1)
      medidas.encabezado.slice(1).forEach((c, i) => {
        const f = medidas.fila[i + 1]
        expect(Math.abs(c.left + c.width / 2 - (f.left + f.width / 2)), `columna ${i + 2}: centro`).toBeLessThanOrEqual(1)
      })
      // "Campeón" arranca donde el nombre; K/D/A, W/L y Nota, centrados sobre su valor.
      expect(Math.abs(medidas.textos[0].left - medidas.nombre.left)).toBeLessThanOrEqual(1)
      medidas.valores.forEach((v, i) => {
        const t = medidas.textos[i + 1]
        expect(Math.abs(t.left + t.width / 2 - (v.left + v.width / 2)), `título ${i + 2} centrado sobre su valor`).toBeLessThanOrEqual(1)
      })
      // Solo visual: los lectores no lo leen como un campeón más.
      await expect(page.locator('.lista-lateral--campeones > li').first()).toHaveAttribute('aria-hidden', 'true')
      expect(await page.locator('.lista-lateral--campeones').getByRole('link').count()).toBe(3)
    })

    test('campeones: KDA, % y Nota repartidos en el ancho, con el valor centrado en su columna', async ({ page }) => {
      const medidas = await page.locator('a.fila-campeon').first().evaluate((f) => {
        const celdas = [...f.children].map((c) => c.getBoundingClientRect())
        const valores = [...f.children].slice(1).map((c) => c.firstElementChild!.getBoundingClientRect())
        return { fila: f.getBoundingClientRect(), celdas, valores }
      })
      // Cada valor centrado en su celda.
      medidas.valores.forEach((v, i) => {
        const celda = medidas.celdas[i + 1]
        expect(Math.abs(v.left + v.width / 2 - (celda.left + celda.width / 2)), `valor ${i + 2} centrado`).toBeLessThanOrEqual(1)
      })
      // Con lugar de sobra, los números no quedan apretados a la derecha: KDA y % ocupan más que su contenido.
      if (ancho >= 1024) {
        medidas.valores.slice(0, 2).forEach((v, i) => {
          expect(medidas.celdas[i + 1].width - v.width, `columna ${i + 2} con aire`).toBeGreaterThan(8)
        })
      }
    })

    test('campeones: el nombre visible conserva al menos 80 px (o entra completo)', async ({ page }) => {
      const nombres = await page.locator('.fila-campeon__nombre .campeon').evaluateAll((els) =>
        els.map((e) => ({ ancho: e.getBoundingClientRect().width, recortado: e.scrollWidth > e.clientWidth })),
      )
      expect(nombres.length).toBeGreaterThan(0)
      for (const n of nombres) {
        // 0,5 px de tolerancia por subpíxeles; un nombre corto que entra completo no tiene piso.
        if (n.recortado) expect(n.ancho).toBeGreaterThanOrEqual(79.5)
      }
    })

    test('fila de partida: resultado, cola y meta completos, sin "…"', async ({ page }) => {
      for (const sel of ['.fila-partida__resultado', '.fila-partida__cola', '.fila-partida__meta']) {
        const medidas = await page.locator(sel).evaluateAll((els) =>
          els.map((e) => ({ ancho: e.scrollWidth - e.clientWidth, puntos: getComputedStyle(e).textOverflow })),
        )
        expect(medidas.length).toBeGreaterThan(0)
        for (const m of medidas) {
          expect(m.ancho, `${sel} recortado`).toBeLessThanOrEqual(0)
          expect(m.puntos, `${sel} con puntos suspensivos`).not.toBe('ellipsis')
        }
      }
      await expect(page.locator('.fila-partida__duracion').first()).toContainText('· Jungla')
    })

    test('"Tu estilo con…" entra completo en su fila y la página no desborda', async ({ page }) => {
      const medidas = await page.locator('.historial > li').evaluateAll((lis) =>
        lis.map((li) => {
          const enlace = li.querySelector('.historial__personaje')!
          const nombre = enlace.querySelector('.campeon__nombre')!
          const caja = li.getBoundingClientRect()
          const r = enlace.getBoundingClientRect()
          return {
            recorteEnlace: enlace.scrollWidth - enlace.clientWidth,
            recorteNombre: nombre.scrollWidth - nombre.clientWidth,
            puntos: [getComputedStyle(enlace).textOverflow, getComputedStyle(nombre).textOverflow],
            dentro: r.left >= caja.left && r.right <= caja.right && r.top >= caja.top && r.bottom <= caja.bottom,
          }
        }),
      )
      for (const m of medidas) {
        expect(m.recorteEnlace).toBeLessThanOrEqual(0)
        expect(m.recorteNombre).toBeLessThanOrEqual(0)
        expect(m.puntos).not.toContain('ellipsis')
        expect(m.dentro).toBe(true)
      }
      await expect(page.locator('.historial__personaje').first()).toHaveAccessibleName('Tu estilo con Aurelion Sol')
      const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
      expect(desborde).toBeLessThanOrEqual(0)
    })

    test('espaciados: solo valores de la escala --espacio-*', async ({ page }) => {
      const sobrantes = await page.evaluate(() => {
        const sonda = document.createElement('div')
        document.body.append(sonda)
        const escala = new Set(['0px'])
        for (const n of ['0-5', '1', '2', '3', '4', '5', '6', '7']) {
          sonda.style.width = `var(--espacio-${n})`
          escala.add(getComputedStyle(sonda).width)
        }
        sonda.remove()
        const props = [
          'rowGap', 'columnGap',
          'paddingTop', 'paddingRight', 'paddingBottom', 'paddingLeft',
          'marginTop', 'marginRight', 'marginBottom', 'marginLeft',
        ] as const
        const selectores = ['.fila-campeon', '.fila-campeon__celda', '.fila-partida', '.fila-partida__juego', '.fila-partida__items', '.equipos-mini', '.historial__personaje']
        const fuera: string[] = []
        for (const s of selectores) {
          for (const el of document.querySelectorAll(s)) {
            const cs = getComputedStyle(el)
            for (const p of props) {
              const v = cs[p]
              if (v === 'auto' || v === 'normal') continue
              if (!escala.has(v)) fuera.push(`${s} ${p}=${v}`)
            }
          }
        }
        return [...new Set(fuera)]
      })
      expect(sobrantes).toEqual([])
    })
  })
}
