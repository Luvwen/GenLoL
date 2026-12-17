/// <reference types="node" />
import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Resumen, ResumenCampeon } from '../api/perfiles'
import { perfil } from '../test-datos'
import { renderizar } from '../test-utils'
import { ColumnaLateral, JugasteCon, ResumenCampeones } from './ColumnaLateral'
import { SelectorIdioma } from './SelectorIdioma'

const RIOT_ID = { nombre: 'Jugador Uno', etiqueta: 'LAS' }
const BASE = '/perfiles/la2/Jugador%20Uno-LAS'

/** Campeón del resumen con los promedios de KAN-57: 152 CS (6,8/min) y 7,1/4,2/8,0. */
function campeon(cambios: Partial<ResumenCampeon>): ResumenCampeon {
  return {
    campeonId: 103,
    partidas: 24,
    victorias: 14,
    winrate: 58.3,
    kda: 3.6,
    notaPromedio: 6.9,
    asesinatosPromedio: 7.1,
    muertesPromedio: 4.2,
    asistenciasPromedio: 8,
    csPromedio: 152,
    csPorMinuto: 6.8,
    ...cambios,
  }
}

const RESUMEN: Record<number, Resumen> = {
  420: {
    campeones: [campeon({ campeonId: 103, partidas: 12, victorias: 7, winrate: 58.3, kda: 3.456, notaPromedio: 6.9 })],
    jugasteCon: [{ nombre: 'Compa ñero', etiqueta: 'A/B?', partidas: 3, victorias: 2, winrate: 66.7 }],
  },
  440: {
    campeones: [campeon({ campeonId: 62, partidas: 1, victorias: 0, winrate: 0, kda: 1, notaPromedio: null })],
    jugasteCon: [],
  },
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
    expect(screen.getByRole('heading', { name: 'LP de Solo/Duo en los últimos 30 días' })).toBeInTheDocument()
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
    // Flex tiene un solo registro de LP: desde KAN-56 se dibuja como un punto.
    expect(screen.getByRole('figure')).toHaveTextContent('Pico: Plata I 60 LP')
    expect(screen.getByText(/Aparecen acá quienes estuvieron en tu equipo/)).toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([url]) => (url as string).endsWith('/lp?cola=440&dias=30'))).toBe(true)
  })

  it('el selector de período pide 24 h, 7 d y 30 d, conserva la cola y cambia el título', async () => {
    const fetchMock = api()
    columna()
    await screen.findByText('12 partidas')
    const pedidos = () => fetchMock.mock.calls.map(([url]) => url as string)
    expect(screen.getByRole('group', { name: 'Lapso' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '30 d' })).toHaveAttribute('aria-pressed', 'true')

    await userEvent.click(screen.getByRole('button', { name: 'Flex' }))
    await userEvent.click(screen.getByRole('button', { name: '24 h' }))
    expect(screen.getByRole('button', { name: '24 h' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('button', { name: 'Flex' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('heading', { name: 'LP de Flex en las últimas 24 horas' })).toBeInTheDocument()
    await screen.findByRole('figure')
    expect(pedidos().some((u) => u.endsWith('/lp?cola=440&dias=1'))).toBe(true)

    await userEvent.click(screen.getByRole('button', { name: '7 d' }))
    expect(screen.getByRole('heading', { name: 'LP de Flex en los últimos 7 días' })).toBeInTheDocument()
    await screen.findByRole('figure')
    expect(pedidos().some((u) => u.endsWith('/lp?cola=440&dias=7'))).toBe(true)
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

describe('resúmenes', () => {
  it('cada campeón muestra Nota, CS (CS/min), KDA con K/D/A y WR con partidas, y lleva a "tu estilo con…"', () => {
    renderizar(<ResumenCampeones campeones={[campeon({})]} region="la2" riotId={RIOT_ID} />)

    const enlace = screen.getByRole('link')
    expect(enlace).toHaveAttribute('href', '/perfil/la2/Jugador%20Uno-LAS/personaje/103')
    expect(enlace).toHaveTextContent(
      'Campeón 103152 CS (6,8/min)KDA 3,60Promedio de asesinatos, muertes y asistencias: 7,1/4,2/8,058 % de victorias24 partidasNota 6,9',
    )
  })

  it('encabezado de columnas Campeón, K/D/A, W/L y Nota, solo visual (KAN-104)', () => {
    const { container } = renderizar(<ResumenCampeones campeones={[campeon({})]} region="la2" riotId={RIOT_ID} />)
    const encabezado = container.querySelector('.fila-campeon--encabezado')!
    expect(Array.from(encabezado.children).map((c) => c.textContent)).toEqual(['Campeón', 'K/D/A', 'W/L', 'Nota'])
    expect(encabezado.closest('li')).toHaveAttribute('aria-hidden', 'true')
    expect(screen.getAllByRole('listitem')).toHaveLength(1)
  })

  it('sin campeones no hay encabezado (KAN-104)', () => {
    const { container } = renderizar(<ResumenCampeones campeones={[]} region="la2" riotId={RIOT_ID} />)
    expect(container.querySelector('.fila-campeon--encabezado')).toBeNull()
  })

  it('la Nota va en una 4ª columna, después de WR/partidas, y no en la columna del campeón', () => {
    renderizar(<ResumenCampeones campeones={[campeon({})]} region="la2" riotId={RIOT_ID} />)
    const celdas = Array.from(screen.getByRole('link').querySelectorAll(':scope > .fila-campeon__celda'))
    expect(celdas).toHaveLength(4)
    expect(celdas[0]).not.toHaveTextContent('6,9')
    expect(celdas[2]).toHaveTextContent('24 partidas')
    expect(celdas[3]).toHaveTextContent('Nota 6,9')
  })

  it('cada fila de campeón tiene 4 celdas en el mismo orden: campeón, KDA, WR y partidas, Nota (KAN-95)', () => {
    renderizar(
      <ResumenCampeones
        campeones={[campeon({ campeonId: 1 }), campeon({ campeonId: 2, partidas: 1, winrate: 100, kda: 10.25, notaPromedio: null })]}
        region="la2"
        riotId={RIOT_ID}
      />,
    )
    const filas = screen.getAllByRole('link').map((l) => Array.from(l.querySelectorAll(':scope > .fila-campeon__celda')))
    for (const celdas of filas) expect(celdas).toHaveLength(4)
    expect(filas[0][1]).toHaveTextContent('KDA 3,60Promedio de asesinatos, muertes y asistencias: 7,1/4,2/8,0')
    expect(filas[0][2]).toHaveTextContent('58 % de victorias24 partidas')
    expect(filas[0][3]).toHaveTextContent('Nota 6,9')
    expect(filas[1][1]).toHaveTextContent('KDA 10,25')
    expect(filas[1][2]).toHaveTextContent('100 % de victorias1 partida')
    expect(filas[1][3]).toHaveTextContent('—')
  })

  it('la Nota de la 4ª columna lleva el color de su nivel', () => {
    renderizar(<ResumenCampeones campeones={[campeon({ notaPromedio: 7 })]} region="la2" riotId={RIOT_ID} />)
    const celdas = screen.getByRole('link').querySelectorAll(':scope > .fila-campeon__celda')
    expect(celdas[3].querySelector('.fila-campeon__nota')).toHaveClass('nivel-6')
  })

  it('sin Nota la 4ª columna muestra "—" y mantiene la columna', () => {
    renderizar(<ResumenCampeones campeones={[campeon({ notaPromedio: null })]} region="la2" riotId={RIOT_ID} />)
    const celdas = screen.getByRole('link').querySelectorAll(':scope > .fila-campeon__celda')
    expect(celdas).toHaveLength(4)
    expect(celdas[3]).toHaveTextContent('—')
  })

  it('KDA, WR y Nota usan la escala de KAN-55, incluido el límite inferior', () => {
    // KDA 3,5 → nivel 6; 52 % → nivel 5; Nota 7 → nivel 6.
    renderizar(<ResumenCampeones campeones={[campeon({ kda: 3.5, winrate: 52, notaPromedio: 7 })]} region="la2" riotId={RIOT_ID} />)
    expect(screen.getByText('KDA 3,50')).toHaveClass('nivel-6')
    expect(screen.getByText('52 %', { exact: false }).closest('span')).toHaveClass('nivel-5')
    expect(screen.getByText('7,0').closest('.fila-campeon__nota')).toHaveClass('nivel-6')
  })

  it('borde de excelencia con Nota promedio 9,0 y no con 8,99 ni sin Nota', () => {
    renderizar(
      <ResumenCampeones
        campeones={[
          campeon({ campeonId: 1, notaPromedio: 9 }),
          campeon({ campeonId: 2, notaPromedio: 8.99 }),
          campeon({ campeonId: 3, notaPromedio: null }),
        ]}
        region="la2"
        riotId={RIOT_ID}
      />,
    )
    const [primero, segundo, tercero] = screen.getAllByRole('link')
    expect(primero).toHaveClass('borde-excelencia')
    // El número sigue visible: el borde no es la única señal.
    expect(primero).toHaveTextContent('Nota 9,0')
    expect(segundo).not.toHaveClass('borde-excelencia')
    expect(tercero).not.toHaveClass('borde-excelencia')
  })

  it('con 1 partida y sin duración: promedios, "1 partida" y "–" en el CS/min', () => {
    renderizar(<ResumenCampeones campeones={[campeon({ partidas: 1, csPromedio: 0, csPorMinuto: null })]} region="la2" riotId={RIOT_ID} />)
    expect(screen.getByRole('link')).toHaveTextContent('0 CS (–/min)')
    expect(screen.getByRole('link')).toHaveTextContent('1 partida')
  })

  it('muestra hasta 7 campeones, con separador entre filas y no después de la última', () => {
    renderizar(
      <ResumenCampeones campeones={Array.from({ length: 9 }, (_, i) => campeon({ campeonId: i + 1 }))} region="la2" riotId={RIOT_ID} />,
    )
    expect(screen.getAllByRole('link')).toHaveLength(7)
    const css = readFileSync(resolve('src/index.css'), 'utf8')
    // "li + li": el borde va arriba de cada fila salvo la primera, así que nunca queda uno tras la última.
    expect(css).toMatch(/\.lista-lateral--campeones > li \+ li \{\s*border-top: 1px solid var\(--borde\);/)
    expect(document.querySelector('.lista-lateral--campeones')).not.toBeNull()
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
    const { container } = renderizar(
      <>
        <SelectorIdioma />
        <JugasteCon companeros={[]} region="la2" />
        <ResumenCampeones campeones={RESUMEN[440].campeones} region="la2" riotId={RIOT_ID} />
      </>,
    )
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(screen.getByText(/Players who were on your team/)).toBeInTheDocument()
    expect(screen.getByRole('link')).toHaveTextContent('0% win rate1 game')
    // Encabezado de columnas en inglés (KAN-104).
    const encabezado = container.querySelector('.fila-campeon--encabezado')!
    expect(Array.from(encabezado.children).map((c) => c.textContent)).toEqual(['Champion', 'K/D/A', 'W/L', 'Score'])
  })
})
