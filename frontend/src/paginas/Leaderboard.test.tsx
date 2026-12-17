import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes, useLocation, useSearchParams } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { ColaApex, JugadorLeaderboard, Leaderboard as Datos } from '../api/leaderboard'
import type { Catalogo } from '../api/dataDragon'
import { ProveedorCampeones } from '../componentes/Campeon'
import { SelectorIdioma } from '../componentes/SelectorIdioma'
import { es } from '../i18n/es'
import { en } from '../i18n/en'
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

const catalogo: Catalogo = new Map([
  [103, { nombre: 'Ahri', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/Ahri.png' }],
  [266, { nombre: 'Aatrox', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/Aatrox.png' }],
])

function montar(ruta = '/leaderboard') {
  return renderizar(
    <Routes>
      <Route
        path="/leaderboard"
        element={
          <ProveedorCampeones cargar={async () => catalogo}>
            <Leaderboard />
            <UbicacionActual />
          </ProveedorCampeones>
        }
      />
      <Route path="/perfil/:region/:riotId" element={<p>perfil</p>} />
    </Routes>,
    { ruta },
  )
}

function BotonRol() {
  const [, set] = useSearchParams()
  return <button onClick={() => set({ rol: 'TOP' })}>ir-top</button>
}

function montarConNavegacion() {
  renderizar(
    <Routes>
      <Route
        path="/leaderboard"
        element={
          <ProveedorCampeones cargar={async () => catalogo}>
            <Leaderboard />
            <BotonRol />
          </ProveedorCampeones>
        }
      />
    </Routes>,
    { ruta: '/leaderboard' },
  )
  return { navegar: screen.getByRole('button', { name: 'ir-top' }) }
}

function UbicacionActual() {
  const { search } = useLocation()
  return <span data-testid="busqueda">{search}</span>
}
const AVISO = 'Solo aparecen los jugadores con partidas analizadas; el resto se completa de a poco.'
// El aviso y el vacío tienen una copia visible (aria-hidden) y una región viva solo-lector siempre montada.
const anunciado = (texto: string) => screen.getAllByRole('status').some((e) => e.textContent === texto)
const busqueda = () => screen.getByTestId('busqueda').textContent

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

  it('sin filtros no envía rol ni campeón y no muestra el aviso de datos parciales', async () => {
    const mock = simular(porPagina)
    montar()
    await screen.findByText('Jugador1#LAS')
    const { searchParams } = ultima(mock)
    expect(searchParams.has('rol')).toBe(false)
    expect(searchParams.has('campeon')).toBe(false)
    expect(screen.queryByText(AVISO)).toBeNull()
  })

  it('muestra íconos de rol con nombre accesible y retratos de campeón con alt', async () => {
    simular(() => respuesta(0, [jugador(1, { roles: ['MIDDLE', 'UTILITY', 'XXX'], campeones: ['103', '266', 'abc', '5', '6'] })]))
    montar()
    await screen.findByText('Jugador1#LAS')
    const celdas = within(screen.getAllByRole('row')[1]).getAllByRole('cell')
    expect(within(celdas[2]).getAllByRole('img').map((i) => i.getAttribute('aria-label'))).toEqual(['Mid', 'Soporte'])
    await vi.waitFor(() => expect(within(celdas[5]).getByRole('img', { name: 'Ahri' })).toHaveAttribute('referrerpolicy', 'no-referrer'))
    expect(within(celdas[5]).getByRole('img', { name: 'Aatrox' })).toBeInTheDocument()
    // Hasta 3, y un id no numérico no se dibuja.
    expect(within(celdas[5]).getAllByRole('img')).toHaveLength(3)
  })

  it('elegir rol actualiza la URL, pide rol y vuelve a la página 0; quitarlo lo borra', async () => {
    const mock = simular(porPagina)
    montar()
    await screen.findByText('Jugador1#LAS')
    await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }))
    await screen.findByText('101')
    const selector = screen.getByRole('combobox', { name: 'Rol' })
    await userEvent.selectOptions(selector, 'JUNGLE')
    await vi.waitFor(() => expect(ultima(mock).searchParams.get('rol')).toBe('JUNGLE'))
    expect(ultima(mock).searchParams.get('pagina')).toBe('0')
    expect(busqueda()).toBe('?rol=JUNGLE')
    expect(anunciado(AVISO)).toBe(true)
    await userEvent.selectOptions(selector, '')
    await vi.waitFor(() => expect(ultima(mock).searchParams.has('rol')).toBe(false))
    expect(busqueda()).toBe('')
    expect(screen.queryByText(AVISO)).toBeNull()
  })

  it('elegir campeón y combinarlo con rol; quitar cada uno', async () => {
    const mock = simular(porPagina)
    montar()
    await screen.findByText('Jugador1#LAS')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Rol' }), 'MIDDLE')
    await vi.waitFor(() => expect(busqueda()).toBe('?rol=MIDDLE'))
    const campo = screen.getByRole('combobox', { name: 'Campeón' })
    await userEvent.click(campo)
    await userEvent.click(await screen.findByRole('option', { name: 'Ahri' }))
    await vi.waitFor(() => expect(ultima(mock).searchParams.get('campeon')).toBe('103'))
    expect(ultima(mock).searchParams.get('rol')).toBe('MIDDLE')
    expect(ultima(mock).searchParams.get('pagina')).toBe('0')
    expect(busqueda()).toBe('?rol=MIDDLE&campeon=103')

    await userEvent.click(screen.getByRole('combobox', { name: 'Campeón' }))
    await userEvent.click(within(await screen.findByRole('listbox')).getByRole('option', { name: 'Todos' }))
    await vi.waitFor(() => expect(ultima(mock).searchParams.has('campeon')).toBe(false))
    expect(ultima(mock).searchParams.get('rol')).toBe('MIDDLE')
    expect(screen.getAllByText(AVISO)).toHaveLength(2)
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Rol' }), '')
    await vi.waitFor(() => expect(screen.queryByText(AVISO)).toBeNull())
  })

  it('valores inválidos en la URL se ignoran', async () => {
    const mock = simular(porPagina)
    montar('/leaderboard?rol=%3Cscript%3E&campeon=999999')
    await screen.findByText('Jugador1#LAS')
    // Con el catálogo cargado, el campeón inexistente tampoco se envía.
    await vi.waitFor(() => expect(screen.getByRole('combobox', { name: 'Campeón' })).toHaveValue(''))
    // Mientras el catálogo carga se conserva el id (el backend lo valida); ya cargado, se descarta.
    await vi.waitFor(() => expect(ultima(mock).searchParams.has('campeon')).toBe(false))
    for (const u of urls(mock)) expect(u.searchParams.has('rol')).toBe(false)
    expect(screen.getByRole('combobox', { name: 'Rol' })).toHaveDisplayValue('Todos')
    expect(screen.queryByText(AVISO)).toBeNull()
  })

  it('rol y campeón válidos en la URL se envían y muestran el aviso', async () => {
    const mock = simular(porPagina)
    montar('/leaderboard?rol=TOP&campeon=103')
    await vi.waitFor(() => expect(ultima(mock).searchParams.get('campeon')).toBe('103'))
    expect(ultima(mock).searchParams.get('rol')).toBe('TOP')
    expect(screen.getByRole('combobox', { name: 'Rol' })).toHaveDisplayValue('Top')
    expect(screen.getAllByText(AVISO)).toHaveLength(2)
  })

  it('con filtro y sin resultados muestra el mensaje de vacío filtrado', async () => {
    simular(() => respuesta(0, [], { total: 0, totalPaginas: 0 }))
    montar('/leaderboard?rol=TOP')
    expect((await screen.findAllByText(es['leaderboard.vacioFiltrado'])).length).toBeGreaterThan(0)
  })

  it('las claves nuevas existen en ES y EN', () => {
    for (const clave of ['leaderboard.parcial', 'leaderboard.vacioFiltrado'] as const) {
      expect(es[clave]).toBeTruthy()
      expect(en[clave]).toBeTruthy()
    }
  })

  it('catálogo lento: con ?campeon=103 nunca sale una petición sin campeon', async () => {
    const mock = simular(porPagina)
    let liberar: (c: Catalogo) => void = () => {}
    const lento = new Promise<Catalogo>((r) => (liberar = r))
    renderizar(
      <Routes>
        <Route
          path="/leaderboard"
          element={
            <ProveedorCampeones cargar={() => lento}>
              <Leaderboard />
            </ProveedorCampeones>
          }
        />
      </Routes>,
      { ruta: '/leaderboard?campeon=103' },
    )
    await vi.waitFor(() => expect(mock).toHaveBeenCalled())
    liberar(catalogo)
    await screen.findByText('Jugador1#LAS')
    expect(screen.getAllByText(AVISO)).toHaveLength(2)
    for (const u of urls(mock)) expect(u.searchParams.get('campeon')).toBe('103')
  })

  it('cambio de idioma con filtro de campeón: no se pierde el filtro ni el aviso', async () => {
    const mock = simular(porPagina)
    renderizar(
      <Routes>
        <Route
          path="/leaderboard"
          element={
            <ProveedorCampeones cargar={async () => catalogo}>
              <SelectorIdioma />
              <Leaderboard />
              <UbicacionActual />
            </ProveedorCampeones>
          }
        />
      </Routes>,
      { ruta: '/leaderboard?campeon=103' },
    )
    await screen.findByText('Jugador1#LAS')
    await userEvent.click(screen.getByRole('button', { name: /English/ }))
    await screen.findByText('Page 1 of 2')
    expect(anunciado(en['leaderboard.parcial'])).toBe(true)
    expect(busqueda()).toBe('?campeon=103')
    for (const u of urls(mock)) expect(u.searchParams.get('campeon')).toBe('103')
  })

  it('el vacío filtrado se anuncia en una región role=status', async () => {
    simular(() => respuesta(0, [], { total: 0, totalPaginas: 0 }))
    montar('/leaderboard?rol=TOP')
    await screen.findAllByText(es['leaderboard.vacioFiltrado'])
    expect(anunciado(es['leaderboard.vacioFiltrado'])).toBe(true)
  })

  it('atrás/adelante con otro rol vuelve a la página 0', async () => {
    const mock = simular(porPagina)
    const { navegar } = montarConNavegacion()
    await screen.findByText('Jugador1#LAS')
    await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }))
    await screen.findByText('101')
    await userEvent.click(navegar)
    await vi.waitFor(() => expect(ultima(mock).searchParams.get('rol')).toBe('TOP'))
    expect(ultima(mock).searchParams.get('pagina')).toBe('0')
  })

  it('muestra los textos en inglés', async () => {
    localStorage.setItem('genlol.idioma', 'en')
    simular(() => respuesta(0, [jugador(1, { nombreJuego: null, etiqueta: null })]))
    montar()
    expect(await screen.findByText('Unidentified player')).toBeInTheDocument()
    expect(screen.getByRole('columnheader', { name: 'Summoner' })).toBeInTheDocument()
    expect(screen.getByText('120W · 80L · 60%')).toBeInTheDocument()
    expect(screen.getByText('Page 1 of 2')).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Role' })).toHaveDisplayValue('All')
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
