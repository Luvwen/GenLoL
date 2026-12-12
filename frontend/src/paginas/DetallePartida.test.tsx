import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { en } from '../i18n/en'
import { detalle, participante } from '../test-datos'
import { renderizar } from '../test-utils'
import { DetallePartida, rutaDatosPartida } from './DetallePartida'

const URL_DETALLE = '/partida/LA2_1?jugador=Jugador%20Uno-LAS'
const URL_RASGOS = `${URL_DETALLE}&vista=rasgos`

function responder(estado: number, cuerpo: unknown) {
  const fetchMock = vi.fn(async (_url: string) => new Response(JSON.stringify(cuerpo), { status: estado }))
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const rutas = (
  <Routes>
    <Route path="/partida/:id" element={<DetallePartida />} {...rutaDatosPartida} />
  </Routes>
)

describe('detalle de Partida', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('el jugador consultado ve su Nota y su Puesto', async () => {
    responder(200, detalle())
    renderizar(rutas, { ruta: URL_RASGOS })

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
    renderizar(rutas, { ruta: URL_RASGOS })

    const tarjeta = await screen.findByRole('region', { name: 'Jugador Uno#LAS' })
    const estilo = within(tarjeta).getByRole('region', { name: 'Estilo de juego' })
    expect(within(estilo).getByText('CS a los 10 minutos')).toBeInTheDocument()
    expect(within(estilo).getByText('muere un 92 % más que la media')).toBeInTheDocument()
    expect(screen.queryByText('Visión negada')).not.toBeInTheDocument()
  })

  it('sin rasgos (o con una API anterior) la tarjeta dice que no hay datos suficientes', async () => {
    const { rasgos: _sinRasgos, ...anterior } = participante(1)
    responder(200, detalle({ participantes: [anterior, ...detalle().participantes.slice(1)] }))
    renderizar(rutas, { ruta: URL_RASGOS })

    const tarjeta = await screen.findByRole('region', { name: 'Jugador Uno#LAS' })
    expect(within(tarjeta).getByText('Datos insuficientes para mostrar rasgos.')).toBeInTheDocument()
  })

  it('el Desglose explica la Nota métrica por métrica frente al promedio', async () => {
    responder(200, detalle())
    renderizar(rutas, { ruta: URL_RASGOS })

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

  it('abre en Resumen: dos equipos de 5, en orden de Puesto, y elegir uno abre sus rasgos', async () => {
    responder(200, detalle())
    renderizar(rutas, { ruta: '/partida/LA2_1' })

    const azul = await screen.findByRole('region', { name: 'Equipo azul Victoria' })
    const rojo = screen.getByRole('region', { name: 'Equipo rojo Derrota' })
    expect(within(azul).getAllByRole('listitem').map((li) => within(li).getByRole('button').textContent)).toEqual([
      'Jugador Uno#LAS',
      'Jugador 2#LAS',
      'Jugador 3#LAS',
      'Jugador 4#LAS',
      'Jugador 5#LAS',
    ])
    expect(within(rojo).getAllByRole('listitem')).toHaveLength(5)
    expect(screen.getByRole('tab', { name: 'Resumen' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.queryByRole('region', { name: /#LAS/ })).not.toBeInTheDocument()

    await userEvent.click(within(azul).getByRole('button', { name: 'Jugador 3#LAS' }))

    expect(screen.getByRole('tab', { name: 'Nota y rasgos' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('region', { name: 'Jugador 3#LAS' })).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Participante' })).toHaveDisplayValue('Jugador 3#LAS')
  })

  it('con un jugador en la URL también abre en Resumen, con su fila marcada; ?vista=equipos sigue valiendo (KAN-68)', async () => {
    for (const ruta of [URL_DETALLE, `${URL_DETALLE}&vista=equipos`, `${URL_DETALLE}&vista=otra`]) {
      responder(200, detalle())
      const { unmount } = renderizar(rutas, { ruta })
      expect(await screen.findByRole('tab', { name: 'Resumen' })).toHaveAttribute('aria-selected', 'true')
      expect(screen.getByRole('button', { name: 'Jugador Uno#LAS' })).toHaveAttribute('aria-pressed', 'true')
      await userEvent.click(screen.getByRole('tab', { name: 'Nota y rasgos' }))
      expect(screen.getByRole('region', { name: 'Jugador Uno#LAS' })).toBeInTheDocument()
      unmount()
    }
  })

  it('en la pestaña de rasgos se puede cambiar de participante con el selector', async () => {
    const participantes = detalle().participantes.map((p, i) =>
      i === 7
        ? participante(8, {
            rasgos: {
              estado: 'CLASIFICADO',
              fortalezas: [{ rasgo: 'VISION_NEGADA', valor: 1, media: 0.5, diferenciaPorcentual: 100, muestra: 40 }],
              puntosDebiles: [],
            },
          })
        : p,
    )
    responder(200, detalle({ participantes }))
    renderizar(rutas, { ruta: URL_RASGOS })
    await screen.findByRole('region', { name: 'Jugador Uno#LAS' })

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Participante' }), 'Jugador 8#LAS')

    const tarjeta = screen.getByRole('region', { name: 'Jugador 8#LAS' })
    expect(within(tarjeta).getByText('Visión negada')).toBeInTheDocument()
    expect(within(tarjeta).getByText('Puesto 8 de 10')).toBeInTheDocument()
  })

  it('las pestañas del detalle se recorren con el teclado', async () => {
    responder(200, detalle())
    renderizar(rutas, { ruta: URL_RASGOS })
    const rasgos = await screen.findByRole('tab', { name: 'Nota y rasgos' })
    expect(rasgos).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('tabpanel')).toHaveAccessibleName('Nota y rasgos')

    rasgos.focus()
    await userEvent.keyboard('{ArrowLeft}')

    expect(screen.getByRole('tab', { name: 'Resumen' })).toHaveFocus()
    expect(screen.getByRole('tabpanel')).toHaveAccessibleName('Resumen')
    expect(screen.getAllByRole('region', { name: /^Equipo / })).toHaveLength(2)
  })

  it('con un Abandono: último de su equipo, sin Nota y con el aviso de Partida marcada', async () => {
    const participantes = [...Array.from({ length: 9 }, (_, i) => participante(i + 2, { puesto: i + 1 })),
      participante(1, { abandono: true, estado: 'ABANDONO', nota: null, puesto: 10, desglose: [] })]
    responder(200, detalle({ marcada: true, participantes }))
    renderizar(rutas, { ruta: URL_RASGOS })

    expect(await screen.findByText(/Partida con un Abandono/)).toBeInTheDocument()
    const tarjeta = screen.getByRole('region', { name: 'Jugador Uno#LAS' })
    expect(tarjeta).toHaveTextContent('abandonó la Partida')
    expect(within(tarjeta).queryByRole('term')).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('tab', { name: 'Resumen' }))
    const azul = within(screen.getByRole('region', { name: /^Equipo azul/ })).getAllByRole('listitem')
    expect(within(azul[4]).getByText('Abandono')).toBeInTheDocument()
    expect(within(azul[4]).getByText('Puesto 10')).toBeInTheDocument()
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
    renderizar(rutas, { ruta: URL_RASGOS })

    expect(await screen.findAllByText(/no se evalúa/)).toHaveLength(2)
    expect(screen.queryByRole('term')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('tab', { name: 'Resumen' }))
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
    renderizar(rutas, { ruta: URL_RASGOS })

    expect(await screen.findAllByText(/terminada por Remake/)).toHaveLength(2)
    expect(screen.queryByRole('term')).not.toBeInTheDocument()
  })

  it('una Partida sin participantes muestra el estado vacío en las dos pestañas', async () => {
    responder(200, { ...detalle(), participantes: [] })
    renderizar(rutas, { ruta: '/partida/LA2_1' })

    expect(await screen.findByText('Esta Partida no tiene participantes guardados.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('tab', { name: 'Nota y rasgos' }))
    expect(await screen.findByText('Esta Partida no tiene participantes guardados.')).toBeInTheDocument()
  })

  it('si el jugador de la URL no está en la Partida, lo avisa', async () => {
    responder(200, detalle())
    renderizar(rutas, { ruta: '/partida/LA2_1?jugador=Otro-XYZ&vista=rasgos' })

    expect(await screen.findByText(/no está en esta Partida/)).toBeInTheDocument()
    // En rasgos, al no estar, se ve el primero por Puesto (elegible con el selector).
    expect(screen.getByRole('region', { name: 'Jugador Uno#LAS' })).toBeInTheDocument()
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
    renderizar(rutas, { ruta: URL_RASGOS })

    expect(screen.getByRole('status')).toHaveTextContent('Cargando')
    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByRole('heading', { name: 'Página no encontrada' })).toBeInTheDocument()
  })

  it('un id con formato inválido no llama a la API', async () => {
    const fetchMock = responder(200, detalle())
    renderizar(rutas, { ruta: '/partida/..%2Fadmin' })

    expect(await screen.findByRole('heading', { name: 'Página no encontrada' })).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('en inglés todos los textos salen del diccionario EN', async () => {
    localStorage.setItem('genlol.idioma', 'en')
    responder(200, detalle())
    renderizar(rutas, { ruta: URL_RASGOS })

    expect(await screen.findByText(en['desglose.titulo'])).toBeInTheDocument()
    expect(screen.getByText('Rank 1 of 10')).toBeInTheDocument()
    expect(screen.getByText(en['metrica.PARTICIPACION_KILLS'])).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: en['detalle.vista.rasgos'] })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('tab', { name: en['detalle.vista.equipos'] }))
    expect(screen.getByRole('region', { name: 'Blue team Victory' })).toHaveTextContent(en['detalle.objetivo.dragones'])
  })
})
