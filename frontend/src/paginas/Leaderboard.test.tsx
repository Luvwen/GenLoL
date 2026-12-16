import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { ColaApex, JugadorLeaderboard, Leaderboard as Datos } from '../api/leaderboard'
import { renderizar } from '../test-utils'
import { Leaderboard } from './Leaderboard'

const cola = (cambios: Partial<ColaApex> = {}): ColaApex => ({
  tier: 'MASTER',
  ligaPuntos: 597,
  victorias: 120,
  derrotas: 80,
  winrate: 60,
  ...cambios,
})

const jugador = (rank: number, cambios: Partial<JugadorLeaderboard> = {}): JugadorLeaderboard => ({
  rank,
  nombreJuego: `Jugador${rank}`,
  etiqueta: 'LAS',
  iconoId: null,
  region: 'la2',
  tier: 'MASTER',
  ligaPuntos: 597,
  solo: cola(),
  flex: null,
  roles: [],
  campeones: [],
  ...cambios,
})

const respuesta = (pagina: number, jugadores: JugadorLeaderboard[], cambios: Partial<Datos> = {}): Datos => ({
  cola: 'solo',
  region: null,
  pagina,
  tamano: 100,
  total: 150,
  totalPaginas: 2,
  actualizadoEn: '2026-12-01T20:00:00Z',
  jugadores,
  ...cambios,
})

function simular(generar: (url: URL) => Datos) {
  const mock = vi.fn(async (url: string) => new Response(JSON.stringify(generar(new URL(url))), { status: 200 }))
  vi.stubGlobal('fetch', mock)
  return mock
}

const urls = (mock: ReturnType<typeof simular>) => mock.mock.calls.map(([u]) => new URL(u))
const ultima = (mock: ReturnType<typeof simular>) => urls(mock).at(-1)!

function montar() {
  return renderizar(
    <Routes>
      <Route path="/leaderboard" element={<Leaderboard />} />
      <Route path="/perfil/:region/:riotId" element={<p>perfil</p>} />
    </Routes>,
    { ruta: '/leaderboard' },
  )
}

const porPagina = (url: URL) => (url.searchParams.get('pagina') === '1' ? respuesta(1, [jugador(101)]) : respuesta(0, [jugador(1), jugador(2)]))

describe('Leaderboard', () => {
  beforeEach(() => {
    localStorage.clear()
    localStorage.setItem('genlol.idioma', 'es')
  })
  afterEach(() => vi.unstubAllGlobals())

  it('muestra los encabezados de las 6 columnas', async () => {
    simular(porPagina)
    montar()
    await screen.findByText('Jugador1#LAS')
    const tabla = screen.getByRole('table', { name: 'Leaderboard Apex' })
    const nombres = within(tabla)
      .getAllByRole('columnheader')
      .map((c) => c.textContent)
    expect(nombres).toEqual(['Rank', 'Invocador', 'Roles', 'Solo/Duo', 'Flex', 'Campeones más jugados'])
  })

  it('el selector de cola pide cola=flex y vuelve a la página 0', async () => {
    const mock = simular(porPagina)
    montar()
    await screen.findByText('Jugador1#LAS')
    expect(ultima(mock).searchParams.get('cola')).toBe('solo')
    await userEvent.click(screen.getByRole('radio', { name: 'Flex' }))
    await vi.waitFor(() => expect(ultima(mock).searchParams.get('cola')).toBe('flex'))
    expect(ultima(mock).searchParams.get('pagina')).toBe('0')
  })

  it('muestra tier, LP, victorias, derrotas y winrate', async () => {
    simular(() => respuesta(0, [jugador(1, { solo: cola(), flex: cola({ tier: 'GRANDMASTER', ligaPuntos: 700, victorias: 10, derrotas: 5, winrate: 67 }) })]))
    montar()
    await screen.findByText('MASTER 597 LP')
    expect(screen.getByText('120v · 80d · 60%')).toBeInTheDocument()
    expect(screen.getByText('GRANDMASTER 700 LP')).toBeInTheDocument()
    expect(screen.getByText('10v · 5d · 67%')).toBeInTheDocument()
  })

  it('muestra "—" para cola nula y para roles y campeones vacíos', async () => {
    simular(() => respuesta(0, [jugador(1)]))
    montar()
    await screen.findByText('Jugador1#LAS')
    const celdas = within(screen.getAllByRole('row')[1]).getAllByRole('cell')
    expect(celdas[2]).toHaveTextContent('—')
    expect(celdas[4]).toHaveTextContent('—')
    expect(celdas[5]).toHaveTextContent('—')
  })

  it('sin Riot ID muestra un placeholder sin enlace; con Riot ID enlaza codificado', async () => {
    simular(() =>
      respuesta(0, [
        jugador(1, { nombreJuego: null, etiqueta: null }),
        jugador(2, { nombreJuego: 'Ñandú Raro', etiqueta: 'A&B1', region: 'LA2' }),
      ]),
    )
    montar()
    expect(await screen.findByText('Jugador sin identificar')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /sin identificar/ })).toBeNull()
    const enlace = screen.getByRole('link', { name: 'Ñandú Raro#A&B1' })
    expect(enlace).toHaveAttribute('href', `/perfil/la2/${encodeURIComponent('Ñandú Raro-A&B1')}`)
    expect(screen.getByText('Ñandú Raro#A&B1')).toHaveAttribute('title', 'Ñandú Raro#A&B1')
  })

  it('rol y campeón están deshabilitados, dicen Próximamente y no se envían', async () => {
    const mock = simular(porPagina)
    montar()
    await screen.findByText('Jugador1#LAS')
    for (const nombre of ['Rol', 'Campeón']) {
      const filtro = screen.getByRole('combobox', { name: nombre })
      expect(filtro).toBeDisabled()
      expect(filtro).toHaveAttribute('aria-disabled', 'true')
      expect(filtro).toHaveDisplayValue('Próximamente')
    }
    const { searchParams } = ultima(mock)
    expect(searchParams.has('rol')).toBe(false)
    expect(searchParams.has('campeon')).toBe(false)
  })

  it('muestra los textos en inglés', async () => {
    localStorage.setItem('genlol.idioma', 'en')
    simular(() => respuesta(0, [jugador(1, { nombreJuego: null, etiqueta: null })]))
    montar()
    expect(await screen.findByText('Unidentified player')).toBeInTheDocument()
    expect(screen.getByRole('columnheader', { name: 'Summoner' })).toBeInTheDocument()
    expect(screen.getByText('120W · 80L · 60%')).toBeInTheDocument()
    expect(screen.getByText('Page 1 of 2')).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Role' })).toHaveDisplayValue('Coming soon')
  })

  it('pagina: siguiente pide pagina=1 y anterior queda deshabilitado en la página 0', async () => {
    const mock = simular(porPagina)
    montar()
    await screen.findByText('Jugador1#LAS')
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeDisabled()
    expect(screen.getByText('Página 1 de 2')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }))
    expect(await screen.findByText('101')).toBeInTheDocument()
    expect(ultima(mock).searchParams.get('pagina')).toBe('1')
    expect(screen.getByText('Página 2 de 2')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Siguiente' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeEnabled()
  })

  it('filtra por región, vuelve a la página 0 y "Todas" no envía region', async () => {
    const mock = simular(porPagina)
    montar()
    await screen.findByText('Jugador1#LAS')
    expect(ultima(mock).searchParams.has('region')).toBe(false)
    await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }))
    await screen.findByText('101')
    const selector = screen.getByRole('combobox', { name: 'Región' })
    await userEvent.selectOptions(selector, 'br1')
    await vi.waitFor(() => expect(ultima(mock).searchParams.get('region')).toBe('br1'))
    expect(ultima(mock).searchParams.get('pagina')).toBe('0')
    await userEvent.selectOptions(selector, 'todas')
    await vi.waitFor(() => expect(ultima(mock).searchParams.has('region')).toBe(false))
  })
})
