import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Resumen } from '../api/perfiles'
import { perfil } from '../test-datos'
import { renderizar } from '../test-utils'
import { ColumnaLateral, JugasteCon, RangosPorCola, ResumenCampeones } from './ColumnaLateral'
import { SelectorIdioma } from './SelectorIdioma'

const SOLO = { id: 420, nombre: 'Ranked Solo/Duo', evaluable: true }
const RIOT_ID = { nombre: 'Jugador Uno', etiqueta: 'LAS' }
const BASE = '/perfiles/la2/Jugador%20Uno-LAS'

const RESUMEN: Record<number, Resumen> = {
  420: {
    campeones: [{ campeonId: 103, partidas: 12, victorias: 7, winrate: 58.3, kda: 3.456, notaPromedio: 6.9 }],
    jugasteCon: [{ nombre: 'Compa ñero', etiqueta: 'A/B?', partidas: 3, victorias: 2, winrate: 66.7 }],
  },
  440: { campeones: [{ campeonId: 62, partidas: 1, victorias: 0, winrate: 0, kda: 1, notaPromedio: null }], jugasteCon: [] },
}
const SERIES: Record<number, unknown> = {
  420: [
    { fecha: '2026-11-01T00:00:00Z', tier: 'GOLD', division: 'II', lp: 60 },
    { fecha: '2026-11-05T00:00:00Z', tier: 'GOLD', division: 'I', lp: 10 },
  ],
  440: [{ fecha: '2026-11-01T00:00:00Z', tier: 'SILVER', division: 'I', lp: 60 }],
}

/** API simulada: resumen y serie por cola; registra cada pedido. */
function api({ falla = false } = {}) {
  const fetchMock = vi.fn(async (url: string) => {
    const { pathname, searchParams } = new URL(url)
    const cola = Number(searchParams.get('cola'))
    if (falla) return new Response('{}', { status: 500 })
    if (pathname === `${BASE}/resumen`) return Response.json(RESUMEN[cola])
    if (pathname === `${BASE}/lp`) return Response.json(SERIES[cola])
    throw new Error(`sin simular: ${url}`)
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const columna = () =>
  renderizar(<ColumnaLateral perfil={perfil()} region="la2" riotId={RIOT_ID} recarga={0} />)

describe('columna lateral', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('arranca en Solo/Duo con carga y después muestra gráfico, campeones y "jugaste con"', async () => {
    const fetchMock = api()
    columna()

    expect(screen.getAllByRole('status').length).toBeGreaterThan(0)
    expect(await screen.findByRole('figure')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Solo/Duo' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('heading', { name: 'LP de Solo/Duo en 30 días' })).toBeInTheDocument()
    expect(fetchMock.mock.calls.map(([url]) => new URL(url as string).search)).toEqual(
      expect.arrayContaining(['?cola=420&dias=30', '?cola=420']),
    )
    expect(await screen.findByText('12 partidas')).toBeInTheDocument()
    expect(screen.getByText('3 juntos')).toBeInTheDocument()
  })

  it('el selector (con teclado) cambia a Flex el gráfico y los resúmenes', async () => {
    const fetchMock = api()
    columna()
    await screen.findByText('12 partidas')

    // Se llega con Tab, como un usuario de teclado: Solo/Duo y después Flex.
    while (document.activeElement !== screen.getByRole('button', { name: 'Flex' })) await userEvent.tab()
    await userEvent.keyboard('{Enter}')

    expect(screen.getByRole('button', { name: 'Flex' })).toHaveAttribute('aria-pressed', 'true')
    expect(await screen.findByText('1 partida')).toBeInTheDocument()
    expect(screen.getByText(/Datos insuficientes/)).toBeInTheDocument()
    expect(screen.getByText(/Aparecen acá quienes estuvieron en tu equipo/)).toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([url]) => (url as string).endsWith('/lp?cola=440&dias=30'))).toBe(true)
  })

  it('un error deja reintentar', async () => {
    api({ falla: true })
    columna()

    const errores = await screen.findAllByRole('alert')
    expect(errores).toHaveLength(3)
    api()
    await userEvent.click(within(errores[0]).getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByRole('figure')).toBeInTheDocument()
  })

  it('una respuesta de resumen que no es un objeto no rompe la columna', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => Response.json(url.includes('/lp?') ? [] : null)),
    )
    columna()
    expect(await screen.findByText('Todavía no hay partidas en esta cola esta temporada.')).toBeInTheDocument()
    expect(screen.getByText(/Aparecen acá quienes estuvieron en tu equipo/)).toBeInTheDocument()
  })
})

describe('rango por cola', () => {
  it('muestra tier, LP, V-D y WR, y "Sin rango" en la cola que no tiene', () => {
    renderizar(
      <RangosPorCola
        perfil={perfil({
          rangos: [{ cola: SOLO, tier: 'EMERALD', division: 'III', lp: 7, victorias: 30, derrotas: 10, registradoEn: '' }],
        })}
      />,
    )
    const filas = document.querySelectorAll('.rangos-cola__fila')
    expect(filas[0]).toHaveTextContent('Solo/DuoEsmeralda III 7 LP30 V · 10 D · 75 % de victorias')
    expect(filas[1]).toHaveTextContent('FlexSin rango')
  })
})

describe('resúmenes', () => {
  it('cada campeón muestra partidas, WR, KDA y Nota, y lleva a "tu estilo con…"', () => {
    renderizar(<ResumenCampeones campeones={RESUMEN[420].campeones} region="la2" riotId={RIOT_ID} />)

    const enlace = screen.getByRole('link')
    expect(enlace).toHaveAttribute('href', '/perfil/la2/Jugador%20Uno-LAS/personaje/103')
    expect(enlace).toHaveTextContent('12 partidas58 % de victoriasKDA 3,46Nota 6,9')
  })

  it('sin campeones muestra un texto', () => {
    renderizar(<ResumenCampeones campeones={[]} region="la2" riotId={RIOT_ID} />)
    expect(screen.getByText('Todavía no hay partidas en esta cola esta temporada.')).toBeInTheDocument()
  })

  it('"jugaste con" codifica el Riot ID en el link y lo muestra como texto', () => {
    renderizar(
      <JugasteCon
        companeros={[...RESUMEN[420].jugasteCon, { nombre: '<b>x</b>', etiqueta: 'LAS', partidas: 2, victorias: 1, winrate: 50 }]}
        region="la2"
      />,
    )
    const enlaces = screen.getAllByRole('link')
    expect(enlaces[0]).toHaveAttribute('href', '/perfil/la2/Compa%20%C3%B1ero-A%2FB%3F')
    expect(enlaces[0]).toHaveTextContent('Compa ñero#A/B?3 juntos67 % de victorias')
    expect(enlaces[1]).toHaveTextContent('<b>x</b>#LAS')
    expect(document.querySelector('b')).toBeNull()
  })

  it('los textos cambian a inglés', async () => {
    renderizar(
      <>
        <SelectorIdioma />
        <JugasteCon companeros={[]} region="la2" />
        <ResumenCampeones campeones={RESUMEN[440].campeones} region="la2" riotId={RIOT_ID} />
      </>,
    )
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(screen.getByText(/Players who were on your team/)).toBeInTheDocument()
    expect(screen.getByRole('link')).toHaveTextContent('1 game0% win rate')
  })
})
