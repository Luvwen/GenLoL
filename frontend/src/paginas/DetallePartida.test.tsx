import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { en } from '../i18n/en'
import { ProveedorIdioma } from '../i18n/idioma'
import { detalle, participante } from '../test-datos'
import { renderizar } from '../test-utils'
import { DetallePartida } from './DetallePartida'

const URL_DETALLE = '/partida/LA2_1?jugador=Jugador%20Uno-LAS'

function responder(estado: number, cuerpo: unknown) {
  const fetchMock = vi.fn(async (_url: string) => new Response(JSON.stringify(cuerpo), { status: estado }))
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const rutas = (
  <Routes>
    <Route path="/partida/:id" element={<DetallePartida />} />
  </Routes>
)

describe('detalle de Partida', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('el jugador consultado ve su Nota y su Puesto', async () => {
    responder(200, detalle())
    renderizar(rutas, { ruta: URL_DETALLE })

    const tarjeta = await screen.findByRole('region', { name: 'Jugador Uno#LAS' })
    expect(within(tarjeta).getByText('8,9')).toBeInTheDocument()
    expect(within(tarjeta).getByText('Puesto 1 de 10')).toBeInTheDocument()
  })

  it('la tarjeta del consultado muestra su estilo de juego y la tabla no muestra el de los demás', async () => {
    const participantes = detalle().participantes.map((_, i) =>
      i === 0
        ? participante(1, {
            rasgos: {
              estado: 'CLASIFICADO',
              fortalezas: [{ rasgo: 'CS_10', valor: 80, media: 50, diferenciaPorcentual: 60, muestra: 40 }],
              puntosDebiles: [{ rasgo: 'MUERTES', valor: 0.4, media: 0.21, diferenciaPorcentual: -92, muestra: 40 }],
            },
          })
        : participante(i + 1, {
            rasgos: {
              estado: 'CLASIFICADO',
              fortalezas: [{ rasgo: 'VISION_NEGADA', valor: 1, media: 0.5, diferenciaPorcentual: 100, muestra: 40 }],
              puntosDebiles: [],
            },
          }),
    )
    responder(200, detalle({ participantes }))
    renderizar(rutas, { ruta: URL_DETALLE })

    const tarjeta = await screen.findByRole('region', { name: 'Jugador Uno#LAS' })
    const estilo = within(tarjeta).getByRole('region', { name: 'Estilo de juego' })
    expect(within(estilo).getByText('CS a los 10 minutos')).toBeInTheDocument()
    expect(within(estilo).getByText('muere un 92 % más que la media')).toBeInTheDocument()
    expect(screen.queryByText('Visión negada')).not.toBeInTheDocument()
  })

  it('sin rasgos (o con una API anterior) la tarjeta dice que no hay datos suficientes', async () => {
    const { rasgos: _sinRasgos, ...anterior } = participante(1)
    responder(200, detalle({ participantes: [anterior as never, ...detalle().participantes.slice(1)] }))
    renderizar(rutas, { ruta: URL_DETALLE })

    const tarjeta = await screen.findByRole('region', { name: 'Jugador Uno#LAS' })
    expect(within(tarjeta).getByText('Datos insuficientes para mostrar rasgos.')).toBeInTheDocument()
  })

  it('el Desglose explica la Nota métrica por métrica frente al promedio', async () => {
    responder(200, detalle())
    renderizar(rutas, { ruta: URL_DETALLE })

    const tarjeta = await screen.findByRole('region', { name: 'Jugador Uno#LAS' })
    const metricas = within(tarjeta).getAllByRole('term').map((dt) => dt.textContent)
    expect(metricas).toEqual([
      'KDA',
      'Participación en kills',
      'Daño a campeones del equipo',
      'Oro por minuto',
      'CS por minuto',
      'Puntaje de visión',
      'Daño a objetivos',
    ])
    expect(within(tarjeta).getByText('68 %')).toBeInTheDocument()
    expect(within(tarjeta).getByText('promedio 45 %')).toBeInTheDocument()
    expect(within(tarjeta).getAllByText('por debajo del promedio')).toHaveLength(1)
  })

  it('muestra los 10 Participantes ordenados por Puesto y deja elegir de quién ver el Desglose', async () => {
    responder(200, detalle())
    renderizar(rutas, { ruta: '/partida/LA2_1' })

    const filas = within((await screen.findAllByRole('rowgroup'))[1]).getAllByRole('row')
    expect(filas).toHaveLength(10)
    expect(filas.map((f) => within(f).getAllByRole('cell')[0].textContent)).toEqual(['1', '2', '3', '4', '5', '6', '7', '8', '9', '10'])
    expect(screen.queryByRole('region', { name: /#LAS/ })).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Jugador 3#LAS' }))

    expect(screen.getByRole('region', { name: 'Jugador 3#LAS' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Jugador 3#LAS' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('con un Abandono: último, sin Nota y con el aviso de Partida marcada', async () => {
    const participantes = [...Array.from({ length: 9 }, (_, i) => participante(i + 2, { puesto: i + 1 })),
      participante(1, { abandono: true, estado: 'ABANDONO', nota: null, puesto: 10, desglose: [] })]
    responder(200, detalle({ marcada: true, participantes }))
    renderizar(rutas, { ruta: URL_DETALLE })

    expect(await screen.findByText(/Partida con un Abandono/)).toBeInTheDocument()
    const filas = within(screen.getAllByRole('rowgroup')[1]).getAllByRole('row')
    expect(within(filas[9]).getByText('Abandono')).toBeInTheDocument()
    const tarjeta = screen.getByRole('region', { name: 'Jugador Uno#LAS' })
    expect(tarjeta).toHaveTextContent('abandonó la Partida')
    expect(within(tarjeta).queryByRole('term')).not.toBeInTheDocument()
  })

  it('una cola sin Nota explica por qué no hay Desglose', async () => {
    const sinNota = { nota: null, puesto: null, desglose: [] }
    responder(
      200,
      detalle({
        cola: { id: 450, nombre: 'ARAM', evaluable: false },
        participantes: Array.from({ length: 10 }, (_, i) => participante(i + 1, { ...sinNota, estado: 'COLA_NO_EVALUABLE' })),
      }),
    )
    renderizar(rutas, { ruta: URL_DETALLE })

    expect(await screen.findAllByText(/no se evalúa/)).toHaveLength(2)
    expect(screen.queryByRole('term')).not.toBeInTheDocument()
    expect(screen.getAllByText('Sin Nota')).toHaveLength(10)
  })

  it('un Remake explica que nadie tiene Nota', async () => {
    responder(
      200,
      detalle({
        remake: true,
        participantes: Array.from({ length: 10 }, (_, i) =>
          participante(i + 1, { nota: null, puesto: null, desglose: [], estado: 'REMAKE' }),
        ),
      }),
    )
    renderizar(rutas, { ruta: URL_DETALLE })

    expect(await screen.findAllByText(/terminada por Remake/)).toHaveLength(2)
    expect(screen.queryByRole('term')).not.toBeInTheDocument()
  })

  it('si el jugador de la URL no está en la Partida, lo avisa', async () => {
    responder(200, detalle())
    renderizar(rutas, { ruta: '/partida/LA2_1?jugador=Otro-XYZ' })

    expect(await screen.findByText(/no está en esta Partida/)).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: /#/ })).not.toBeInTheDocument()
  })

  it('carga, error con reintento y no encontrada', async () => {
    let llamadas = 0
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        ++llamadas === 1
          ? new Response(JSON.stringify({ codigo: 'ERROR_INTERNO' }), { status: 500 })
          : new Response(JSON.stringify({ codigo: 'PARTIDA_NO_ENCONTRADA' }), { status: 404 }),
      ),
    )
    renderizar(rutas, { ruta: URL_DETALLE })

    expect(screen.getByRole('status')).toHaveTextContent('Cargando')
    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByRole('heading', { name: 'Página no encontrada' })).toBeInTheDocument()
  })

  it('un id con formato inválido no llama a la API', () => {
    const fetchMock = responder(200, detalle())
    renderizar(rutas, { ruta: '/partida/..%2Fadmin' })

    expect(screen.getByRole('heading', { name: 'Página no encontrada' })).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('en inglés todos los textos salen del diccionario EN', async () => {
    localStorage.setItem('genlol.idioma', 'en')
    responder(200, detalle())
    render(
      <ProveedorIdioma>
        <MemoryRouter initialEntries={[URL_DETALLE]}>{rutas}</MemoryRouter>
      </ProveedorIdioma>,
    )

    expect(await screen.findByText(en['desglose.titulo'])).toBeInTheDocument()
    expect(screen.getByText('Rank 1 of 10')).toBeInTheDocument()
    expect(screen.getByText(en['metrica.PARTICIPACION_KILLS'])).toBeInTheDocument()
    expect(screen.getByRole('columnheader', { name: en['detalle.oro'] })).toBeInTheDocument()
  })
})
