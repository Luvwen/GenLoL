import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Link, Route, Routes, type LoaderFunctionArgs } from 'react-router'
import { SalidaConCarga } from '../componentes/SalidaConCarga'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { perfil } from '../test-datos'
import { renderizar } from '../test-utils'
import { cargarPartida } from './DetallePartida'
import { cargarPerfil, Perfil, rutaDatosPerfil } from './Perfil'
import { cargarPersonaje } from './PerfilPersonaje'

/** Argumentos de loader como los arma el router: params de la URL y el Request con su señal. */
function argumentos(params: Record<string, string>, signal = new AbortController().signal): LoaderFunctionArgs {
  return { params, request: new Request('http://localhost/', { signal }), context: undefined } as LoaderFunctionArgs
}

const respuesta = (estado: number, cuerpo: unknown, headers?: Record<string, string>) =>
  new Response(JSON.stringify(cuerpo), { status: estado, headers })

describe('loaders de las páginas (KAN-62)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it.each([
    ['Perfil con región fuera de la lista', () => cargarPerfil(argumentos({ region: 'xx9', riotId: 'Jugador Uno-LAS' }))],
    ['Perfil con Riot ID que intenta salir de la ruta', () => cargarPerfil(argumentos({ region: 'la2', riotId: '../../admin-x' }))],
    ['personaje no numérico', () => cargarPersonaje(argumentos({ region: 'la2', riotId: 'Jugador Uno-LAS', campeonId: '1/../2' }))],
    ['Partida con id fuera de formato', () => cargarPartida(argumentos({ id: '../admin' }))],
  ])('%s: "no encontrada" sin llamar a la API', async (_caso, cargar) => {
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)
    expect(await cargar()).toEqual({ tipo: 'invalida' })
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('la señal del Request del loader llega al fetch, con el Riot ID codificado en la ruta', async () => {
    const fetchMock = vi.fn(async (_url: string, _init?: RequestInit) => respuesta(200, perfil()))
    vi.stubGlobal('fetch', fetchMock)
    const controller = new AbortController()

    const datos = cargarPerfil(argumentos({ region: 'la2', riotId: 'Jugador Uno-LAS' }, controller.signal))

    const [url, init] = fetchMock.mock.calls[0]
    expect(String(url)).toContain('/perfiles/la2/Jugador%20Uno-LAS')
    // El Request copia la señal: abortar la del router aborta la del fetch.
    expect(init?.signal?.aborted).toBe(false)
    controller.abort()
    expect(init?.signal?.aborted).toBe(true)
    expect((await datos).tipo).toBe('valida')
  })

  it('los errores de la API se traducen a estados: 404 propio, 429 con espera acotada y el resto genérico', async () => {
    const respuestas = [
      respuesta(404, { codigo: 'PERFIL_NO_ENCONTRADO' }),
      respuesta(429, { codigo: 'LIMITE' }, { 'Retry-After': '999999' }),
      respuesta(500, { codigo: 'ERROR_INTERNO', detalle: 'stack interno' }),
      respuesta(404, { codigo: 'PARTIDA_NO_ENCONTRADA' }),
    ]
    vi.stubGlobal('fetch', vi.fn(async () => respuestas.shift()!))
    const personaje = { region: 'la2', riotId: 'Jugador Uno-LAS', campeonId: '103' }

    const cargas = [
      cargarPersonaje(argumentos(personaje)),
      cargarPersonaje(argumentos(personaje)),
      cargarPerfil(argumentos({ region: 'la2', riotId: 'Jugador Uno-LAS' })),
      cargarPartida(argumentos({ id: 'LA2_1' })),
    ]
    const resultados = (await Promise.all(cargas)).map((d) => (d.tipo === 'valida' ? d.carga : null))

    expect(resultados).toEqual([
      { tipo: 'perfilNoEncontrado' },
      { tipo: 'error', esperaSegundos: 3600 },
      // Nada del cuerpo del error llega a la pantalla.
      { tipo: 'error' },
      { tipo: 'noEncontrada' },
    ])
  })
})

describe('navegación con loaders (KAN-62)', () => {
  afterEach(() => vi.unstubAllGlobals())

  // Como en el Layout: los enlaces quedan fuera de la salida, que muestra la carga al cambiar de ruta.
  const rutas = (
    <Routes>
      <Route
        element={
          <>
            <Link to="/">inicio</Link>
            <Link to="/perfil/la2/Jugador%20Uno-LAS">ir al perfil</Link>
            <Link to="/perfil/la2/Jugador%20Dos-LAS">otro perfil</Link>
            <SalidaConCarga />
          </>
        }
      >
        <Route path="/" element={<p>inicio</p>} />
        <Route path="/perfil/:region/:riotId" {...rutaDatosPerfil} element={<Perfil />} />
      </Route>
    </Routes>
  )

  it('salir del Perfil mientras carga cancela el pedido y no deja error ni carga colgada', async () => {
    const senales: AbortSignal[] = []
    vi.stubGlobal(
      'fetch',
      vi.fn(
        (_url: string, init?: RequestInit) =>
          new Promise<Response>((_resolver, rechazar) => {
            senales.push(init!.signal!)
            init!.signal!.addEventListener('abort', () => rechazar(new DOMException('abortado', 'AbortError')))
          }),
      ),
    )
    renderizar(rutas)
    await userEvent.click(await screen.findByRole('link', { name: 'ir al perfil' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Cargando')

    await userEvent.click(screen.getByRole('link', { name: 'inicio' }))

    expect(await screen.findByText('inicio', { selector: 'p' })).toBeInTheDocument()
    expect(senales).toHaveLength(1)
    expect(senales[0].aborted).toBe(true)
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('pasar de un Perfil a otro muestra la carga y nunca los datos del anterior', async () => {
    let soltarSegundo: (r: Response) => void = () => {}
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) =>
        String(url).includes('Jugador%20Dos')
          ? new Promise<Response>((resolver) => (soltarSegundo = resolver))
          : Promise.resolve(respuesta(200, perfil())),
      ),
    )
    renderizar(rutas, { ruta: '/perfil/la2/Jugador%20Uno-LAS' })
    expect(await screen.findByRole('heading', { name: 'Jugador Uno#LAS' })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('link', { name: 'otro perfil' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Cargando')
    expect(screen.queryByRole('heading', { name: 'Jugador Uno#LAS' })).not.toBeInTheDocument()

    soltarSegundo(respuesta(200, perfil({ nombre: 'Jugador Dos', etiqueta: 'LAS' })))
    expect(await screen.findByRole('heading', { name: 'Jugador Dos#LAS' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Jugador Uno#LAS' })).not.toBeInTheDocument()
  })
})
