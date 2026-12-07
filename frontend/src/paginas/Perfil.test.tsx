import { act, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes, useNavigate } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { BotonActualizar } from '../componentes/BotonActualizar'
import { FilaPartida } from '../componentes/FilaPartida'
import { partida, perfil } from '../test-datos'
import { renderizar } from '../test-utils'
import { Perfil } from './Perfil'

type Respuesta = { estado?: number; cuerpo: unknown; headers?: Record<string, string> }

/** fetch simulado por método + ruta (sin el host). */
function api(rutas: Record<string, Respuesta | (() => Respuesta)>) {
  const fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    const clave = `${init?.method ?? 'GET'} ${new URL(url).pathname}${new URL(url).search}`
    const r = rutas[clave]
    if (!r) throw new Error(`sin simular: ${clave}`)
    const { estado = 200, cuerpo, headers } = typeof r === 'function' ? r() : r
    return new Response(JSON.stringify(cuerpo), { status: estado, headers })
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const RUTA = '/perfiles/la2/Jugador%20Uno-LAS'

/** Simula atrás/adelante del navegador: cambia la URL sin pasar por los botones de la pantalla. */
function IrA({ url }: { url: string }) {
  const navegar = useNavigate()
  return <button onClick={() => navegar(url)}>ir</button>
}

function renderizarPerfil(url = '/perfil/la2/Jugador%20Uno-LAS', irA?: string) {
  return renderizar(
    <Routes>
      <Route
        path="/perfil/:region/:riotId"
        element={
          <>
            {irA && <IrA url={irA} />}
            <Perfil />
          </>
        }
      />
      <Route path="/partida/:id" element={<p>detalle</p>} />
    </Routes>,
    { ruta: url },
  )
}

const fila = (p = partida()) =>
  renderizar(
    <ol>
      <FilaPartida partida={p} />
    </ol>,
  )

describe('fila del historial', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('una Partida evaluable muestra Nota y Puesto, y nada del Desglose', () => {
    fila()
    const enlace = screen.getByRole('link')
    expect(enlace).toHaveAttribute('href', '/partida/LA2_1')
    expect(within(enlace).getByText('7,9')).toBeInTheDocument()
    expect(within(enlace).getByText('Puesto 2')).toBeInTheDocument()
    expect(within(enlace).getByText('Victoria')).toBeInTheDocument()
    expect(within(enlace).getByText('8 / 2 / 11')).toBeInTheDocument()
    expect(enlace).not.toHaveTextContent(/oro|visión|daño/i)
  })

  it('ARAM, Arena y modos rotativos se muestran sin Nota', () => {
    fila(partida({ cola: { id: 450, nombre: 'ARAM', evaluable: false }, estado: 'COLA_NO_EVALUABLE', nota: null, puesto: null }))
    expect(screen.getByText('Sin Nota')).toBeInTheDocument()
    expect(screen.queryByText(/Puesto/)).not.toBeInTheDocument()
  })

  it('un Remake se identifica con su etiqueta y sin Nota', () => {
    fila(partida({ estado: 'REMAKE', gano: false, nota: null, puesto: null }))
    expect(screen.getAllByText('Remake')).toHaveLength(2)
    expect(screen.queryByText(/Puesto/)).not.toBeInTheDocument()
  })

  it('una Partida marcada lleva una marca visible y explicada', () => {
    fila(partida({ marcada: true }))
    const explicacion = /Partida con un Abandono/
    expect(screen.getByTitle(explicacion)).toBeInTheDocument()
    expect(screen.getByRole('link')).toHaveAccessibleName(explicacion)
  })

  it('si el usuario abandonó, se ve Abandono y no hay Nota', () => {
    fila(partida({ estado: 'ABANDONO', marcada: true, nota: null, puesto: null }))
    expect(screen.getByText('Abandono')).toBeInTheDocument()
    expect(screen.queryByText(/Puesto/)).not.toBeInTheDocument()
  })
})

describe('pantalla de Perfil', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('muestra la carga y después la cabecera y el historial', async () => {
    api({ [`GET ${RUTA}`]: { cuerpo: perfil() } })
    renderizarPerfil()

    expect(screen.getByRole('status')).toHaveTextContent('Cargando')
    expect(await screen.findByRole('heading', { name: 'Jugador Uno#LAS' })).toBeInTheDocument()
    // Los rangos del encabezado también son una lista: se cuentan solo las filas del historial.
    expect(document.querySelectorAll('.historial > li')).toHaveLength(1)
  })

  it('sin Partidas muestra el estado vacío', async () => {
    api({ [`GET ${RUTA}`]: { cuerpo: perfil({ historial: { items: [], pagina: 0, tamano: 20, hayMas: false } }) } })
    renderizarPerfil()

    expect(await screen.findByText(/Todavía no hay Partidas/)).toBeInTheDocument()
  })

  it('un error deja reintentar', async () => {
    let llamadas = 0
    api({ [`GET ${RUTA}`]: () => (++llamadas === 1 ? { estado: 502, cuerpo: { codigo: 'RIOT_NO_DISPONIBLE' } } : { cuerpo: perfil() }) })
    renderizarPerfil()

    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByRole('heading', { name: 'Jugador Uno#LAS' })).toBeInTheDocument()
  })

  it('pagina con la página en la URL', async () => {
    const pedidos = api({
      [`GET ${RUTA}`]: { cuerpo: perfil({ historial: { items: [partida()], pagina: 0, tamano: 20, hayMas: true } }) },
      [`GET ${RUTA}/partidas?pagina=1&tamano=20`]: {
        cuerpo: { items: [partida({ id: 'LA2_2', gano: false })], pagina: 1, tamano: 20, hayMas: false },
      },
    })
    renderizarPerfil()

    await userEvent.click(await screen.findByRole('button', { name: 'Siguiente' }))

    expect(await screen.findByText('Derrota')).toBeInTheDocument()
    expect(screen.getByText('Página 2')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Siguiente' })).toBeDisabled()
    expect(pedidos.mock.calls.some(([url]) => String(url).includes('pagina=1'))).toBe(true)
  })

  it('una URL con la página ya puesta (volver del detalle) abre esa página', async () => {
    api({
      [`GET ${RUTA}`]: { cuerpo: perfil() },
      [`GET ${RUTA}/partidas?pagina=3&tamano=20`]: { cuerpo: { items: [partida({ id: 'LA2_9' })], pagina: 3, tamano: 20, hayMas: false } },
    })
    renderizarPerfil('/perfil/la2/Jugador%20Uno-LAS?pagina=3')

    expect(await screen.findByText('Página 4')).toBeInTheDocument()
  })

  it('si la URL cambia de página (atrás/adelante), no muestra filas de otra página mientras carga', async () => {
    let liberar: () => void = () => {}
    api({
      [`GET ${RUTA}`]: { cuerpo: perfil() },
      [`GET ${RUTA}/partidas?pagina=3&tamano=20`]: { cuerpo: { items: [partida({ id: 'LA2_3' })], pagina: 3, tamano: 20, hayMas: true } },
    })
    const fetchBase = vi.mocked(fetch).getMockImplementation()!
    vi.mocked(fetch).mockImplementation(async (url, init) =>
      String(url).includes('pagina=2')
        ? new Promise<Response>((r) => {
            liberar = () =>
              r(new Response(JSON.stringify({ items: [partida({ id: 'LA2_2', gano: false })], pagina: 2, tamano: 20, hayMas: true })))
          })
        : fetchBase(url as string, init),
    )
    renderizarPerfil('/perfil/la2/Jugador%20Uno-LAS?pagina=3', '/perfil/la2/Jugador%20Uno-LAS?pagina=2')
    expect(await screen.findByText('Página 4')).toBeInTheDocument()
    // La página 1+ se pide al llegar el Perfil: 'Página N' puede verse antes que la lista.
    expect(await screen.findByRole('link', { name: /Puesto/ })).toHaveAttribute('href', '/partida/LA2_3?jugador=Jugador%20Uno-LAS')

    await userEvent.click(screen.getByRole('button', { name: 'ir' }))

    expect(await screen.findByText('Página 3')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Puesto/ })).not.toBeInTheDocument()
    expect(screen.getByText('Cargando…')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Jugador Uno#LAS' })).toBeInTheDocument()
    liberar()
    expect(await screen.findByRole('link', { name: /Puesto/ })).toHaveAttribute('href', '/partida/LA2_2?jugador=Jugador%20Uno-LAS')
  })

  it('Actualizar recarga el historial y avisa cuántas Partidas nuevas llegaron', async () => {
    let actualizado = false
    api({
      [`GET ${RUTA}`]: () => ({
        cuerpo: actualizado
          ? perfil({ historial: { items: [partida({ id: 'LA2_5' }), partida()], pagina: 0, tamano: 20, hayMas: false } })
          : perfil(),
      }),
      [`POST ${RUTA}/actualizar`]: () => {
        actualizado = true
        return { cuerpo: { partidasNuevas: 1, proximaActualizacion: new Date(Date.now() + 300_000).toISOString() } }
      },
    })
    renderizarPerfil()

    await userEvent.click(await screen.findByRole('button', { name: 'Actualizar' }))

    expect(await screen.findByText('Llegó 1 Partida nueva.')).toBeInTheDocument()
    await vi.waitFor(() => expect(document.querySelectorAll('.historial > li')).toHaveLength(2))
    expect(screen.getByRole('button', { name: 'Actualizar' })).toBeDisabled()
  })
})

describe('botón Actualizar', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.useRealTimers()
  })

  const riotId = { nombre: 'Jugador Uno', etiqueta: 'LAS' }

  it('en carga queda ocupado', async () => {
    vi.stubGlobal('fetch', vi.fn(() => new Promise<Response>(() => {})))
    renderizar(<BotonActualizar region="la2" riotId={riotId} proximaActualizacion={null} onActualizado={() => {}} />)

    await userEvent.click(screen.getByRole('button', { name: 'Actualizar' }))

    expect(screen.getByRole('button', { name: 'Actualizando…' })).toHaveAttribute('aria-busy', 'true')
  })

  it('en cooldown queda deshabilitado con el tiempo del servidor y se habilita al vencer', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const proxima = new Date(Date.now() + 125_000).toISOString()
    renderizar(<BotonActualizar region="la2" riotId={riotId} proximaActualizacion={proxima} onActualizado={() => {}} />)

    expect(screen.getByRole('button', { name: 'Actualizar' })).toBeDisabled()
    expect(screen.getByText('Se puede volver a actualizar en 2:05.')).toBeInTheDocument()

    await act(() => vi.advanceTimersByTimeAsync(125_000))
    expect(screen.getByRole('button', { name: 'Actualizar' })).toBeEnabled()
  })

  it('con 429 toma el Retry-After; con otro error lo muestra y deja reintentar', async () => {
    let llamadas = 0
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        ++llamadas === 1
          ? new Response(JSON.stringify({ codigo: 'RIOT_NO_DISPONIBLE' }), { status: 502 })
          : new Response(JSON.stringify({ codigo: 'EN_ESPERA' }), { status: 429, headers: { 'Retry-After': '90' } }),
      ),
    )
    renderizar(<BotonActualizar region="la2" riotId={riotId} proximaActualizacion={null} onActualizado={() => {}} />)

    await userEvent.click(screen.getByRole('button', { name: 'Actualizar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos actualizar')

    await userEvent.click(screen.getByRole('button', { name: 'Actualizar' }))
    expect(await screen.findByText('Se puede volver a actualizar en 1:30.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Actualizar' })).toBeDisabled()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })
})
