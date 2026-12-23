import { afterEach, describe, expect, it, vi } from 'vitest'
import { estadisticas, sinDatos } from '../test-campeones'
import { leerEstadisticas, obtenerEstadisticasCampeon } from './campeones'
import { ApiError, RESPUESTA_INVALIDA } from './cliente'

describe('cliente de estadísticas de campeón (KAN-110)', () => {
  afterEach(() => vi.unstubAllGlobals())

  const api = (respuesta: Response) => {
    const pedido = vi.fn(async (_url: string, _init?: RequestInit) => respuesta)
    vi.stubGlobal('fetch', pedido)
    return pedido
  }

  it('pide la ruta del campeón con solo los filtros elegidos y la señal', async () => {
    const pedido = api(new Response(JSON.stringify(estadisticas())))
    const { signal } = new AbortController()
    const datos = await obtenerEstadisticasCampeon(103, { tier: 'GOLD', region: 'la2' }, signal)
    expect(pedido.mock.calls[0][0]).toMatch(/\/campeones\/103\/estadisticas\?tier=GOLD&region=la2$/)
    expect(pedido.mock.calls[0][1]?.signal).toBe(signal)
    expect(datos.runas?.contenido?.principales).toEqual([8112, 8139, 8138, 8135])
    expect(datos.opciones?.map((o) => o.posicion)).toEqual([4, 5, 6])
  })

  it('un 400 llega como ApiError y un cuerpo de otro campeón, como respuesta inválida', async () => {
    api(new Response(JSON.stringify({ codigo: 'FILTRO_INVALIDO' }), { status: 400 }))
    await expect(obtenerEstadisticasCampeon(103, {})).rejects.toMatchObject({ estado: 400, codigo: 'FILTRO_INVALIDO' })
    api(new Response(JSON.stringify(estadisticas({ campeonId: 1 }))))
    const error = await obtenerEstadisticasCampeon(103, {}).catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ codigo: RESPUESTA_INVALIDA })
  })

  it.each([null, [], 'texto', {}, estadisticas({ partidas: -1 }), estadisticas({ partidasMuestra: 41 }), estadisticas({ winrate: '55' })])(
    'el cuerpo %j es irreconocible',
    (cuerpo) => expect(leerEstadisticas(cuerpo, 103)).toBeNull(),
  )

  it('sin partidas los bloques quedan vacíos, no como no disponibles', () => {
    const datos = leerEstadisticas(sinDatos(), 103)!
    expect(datos.runas).toMatchObject({ partidas: 0, contenido: null })
    expect(datos.cores).toEqual({ partidasConDato: 0, opciones: [] })
    expect(datos.opciones?.every((o) => o.datos?.items.length === 0)).toBe(true)
  })

  it('cuentas que no cuadran dejan el bloque no disponible', () => {
    const base = estadisticas()
    const datos = leerEstadisticas(
      estadisticas({
        runas: { ...base.runas, victorias: 19 },
        hechizos: { ...base.hechizos, partidasConDato: 1 },
        items: { ...base.items, opciones: [{ posicion: 4, partidasConDato: 1, items: base.items.opciones[0].items }] },
      }),
      103,
    )!
    expect(datos.runas).toBeNull()
    expect(datos.hechizos).toBeNull()
    expect(datos.opciones?.map((o) => o.datos)).toEqual([null, null, null])
  })

  const uno = { items: [6655, 3020, 4645], partidas: 2, victorias: 1, winrate: 50 }
  it.each([
    ['ausentes', undefined],
    ['con el contrato anterior', { ...uno, partidasConDato: 3 }],
    ['más de tres', { partidasConDato: 9, opciones: [uno, uno, uno, uno] }],
    ['uno con dos objetos', { partidasConDato: 9, opciones: [uno, { ...uno, items: [6655, 3020] }] }],
    ['uno sin partidas', { partidasConDato: 9, opciones: [{ ...uno, partidas: 0, victorias: 0, winrate: null }] }],
    ['uno con más partidas que el total', { partidasConDato: 1, opciones: [uno] }],
    ['partidas sin ningún core', { partidasConDato: 9, opciones: [] }],
  ])('cores mal formados quedan no disponibles sin romper el resto: %s', (_caso, cores) => {
    const datos = leerEstadisticas(estadisticas({ items: { ...estadisticas().items, cores } }), 103)!
    expect(datos.cores).toBeNull()
    expect(datos.iniciales).not.toBeNull()
    expect(datos.opciones?.[0].datos).not.toBeNull()
  })
})
