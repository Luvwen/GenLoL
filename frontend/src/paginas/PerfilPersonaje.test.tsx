import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import axe from 'axe-core'
import { Route, Routes } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { RasgosPersonaje } from '../api/perfiles'
import { FilaPartida } from '../componentes/FilaPartida'
import { partida } from '../test-datos'
import { renderizar } from '../test-utils'
import { PerfilPersonaje, rutaDatosPersonaje } from './PerfilPersonaje'

const URL = '/perfil/la2/Jugador%20Uno-LAS/personaje/103'
const API = '/perfiles/la2/Jugador%20Uno-LAS/personajes/103/rasgos'

const datos = (cambios: Partial<RasgosPersonaje> = {}): RasgosPersonaje => ({
  estado: 'OK',
  campeonId: 103,
  rol: 'MIDDLE',
  partidasUsadas: 18,
  fortalezas: [{ rasgo: 'CS_10', valor: 80, media: 50, diferenciaPorcentual: 60, muestra: 40 }],
  puntosDebiles: [{ rasgo: 'MUERTES', valor: 0.4, media: 0.21, diferenciaPorcentual: -92, muestra: 40 }],
  ...cambios,
})

const INSUFICIENTES: RasgosPersonaje = {
  estado: 'DATOS_INSUFICIENTES',
  campeonId: 103,
  rol: null,
  partidasUsadas: 0,
  fortalezas: [],
  puntosDebiles: [],
}

/** Respuestas en orden; la última se repite. */
function responder(...respuestas: { estado: number; cuerpo: unknown; cabeceras?: Record<string, string> }[]) {
  let i = 0
  const fetchMock = vi.fn(async (_url: string) => {
    const r = respuestas[Math.min(i++, respuestas.length - 1)]
    return new Response(JSON.stringify(r.cuerpo), { status: r.estado, headers: r.cabeceras })
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const pantalla = (ruta = URL) =>
  renderizar(
    <Routes>
      <Route path="/perfil/:region/:riotId/personaje/:campeonId" element={<PerfilPersonaje />} {...rutaDatosPersonaje} />
    </Routes>,
    { ruta },
  )

const sinContraste = { rules: { 'color-contrast': { enabled: false } } }

describe('perfil por personaje', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('lee región, Riot ID y personaje de la URL y pide los rasgos de ese Perfil, mostrando que carga', async () => {
    const fetchMock = responder({ estado: 200, cuerpo: datos() })
    pantalla()

    expect(screen.getByRole('status')).toHaveTextContent('Cargando…')
    expect(await screen.findByText('CS a los 10 minutos')).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(String(fetchMock.mock.calls[0][0])).toContain(API)
  })

  it('con datos muestra el personaje, el Rol, las Partidas usadas, Fortalezas, Puntos débiles y la vuelta al Perfil', async () => {
    responder({ estado: 200, cuerpo: datos() })
    const { container } = pantalla()

    expect(await screen.findByRole('heading', { level: 1, name: 'Campeón 103' })).toBeInTheDocument()
    expect(screen.getByText('Basado en tus 18 Partidas de Solo/Duo y Flex de esta temporada con este personaje en Mid.')).toBeInTheDocument()
    const estilo = screen.getByRole('region', { name: 'Estilo de juego' })
    expect(within(estilo).getByRole('heading', { level: 3, name: 'Fortalezas' })).toBeInTheDocument()
    expect(within(estilo).getByText('muere un 92 % más que la media')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver al Perfil' })).toHaveAttribute('href', '/perfil/la2/Jugador%20Uno-LAS')
    expect((await axe.run(container, sinContraste)).violations).toEqual([])
  })

  it('sin Partidas de Solo/Duo ni Flex en la temporada avisa que faltan datos, sin Rol ni cantidad', async () => {
    responder({ estado: 200, cuerpo: INSUFICIENTES })
    const { container } = pantalla()

    expect(
      await screen.findByText('Todavía no jugaste Solo/Duo ni Flex con este personaje esta temporada.'),
    ).toBeInTheDocument()
    expect(screen.queryByText(/Basado en/)).not.toBeInTheDocument()
    expect((await axe.run(container, sinContraste)).violations).toEqual([])
  })

  it('con una sola Partida y Roles mixtos (rol null) muestra el texto singular sin Rol', async () => {
    responder({ estado: 200, cuerpo: datos({ rol: null, partidasUsadas: 1 }) })
    pantalla()
    expect(
      await screen.findByText('Basado en tu Partida de Solo/Duo o Flex de esta temporada con este personaje.'),
    ).toBeInTheDocument()
  })

  it('con varias Partidas de Roles mixtos (rol null) no menciona un Rol', async () => {
    responder({ estado: 200, cuerpo: datos({ rol: null, partidasUsadas: 5 }) })
    pantalla()
    expect(
      await screen.findByText('Basado en tus 5 Partidas de Solo/Duo y Flex de esta temporada con este personaje.'),
    ).toBeInTheDocument()
  })

  it('parejo con la media: dice que no hay rasgos destacados', async () => {
    responder({ estado: 200, cuerpo: datos({ fortalezas: [], puntosDebiles: [] }) })
    pantalla()
    expect(await screen.findByText('Sin rasgos destacados frente a la media.')).toBeInTheDocument()
  })

  it('un error genérico se puede reintentar y, si responde, muestra los datos', async () => {
    const fetchMock = responder({ estado: 500, cuerpo: {} }, { estado: 200, cuerpo: datos() })
    const { container } = pantalla()

    expect(await screen.findByRole('alert')).toHaveTextContent('Algo salió mal')
    expect((await axe.run(container, sinContraste)).violations).toEqual([])
    await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByText('CS a los 10 minutos')).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('con 429 dice cuánto esperar y deja reintentar', async () => {
    responder({ estado: 429, cuerpo: { codigo: 'LIMITE_EXCEDIDO' }, cabeceras: { 'Retry-After': '42' } })
    pantalla()

    expect(await screen.findByRole('alert')).toHaveTextContent('Demasiadas consultas seguidas. Probá de nuevo en 42 s.')
    expect(screen.getByRole('button', { name: 'Reintentar' })).toBeEnabled()
  })

  it('un Perfil no guardado muestra que no se encontró, sin importarlo', async () => {
    const fetchMock = responder({ estado: 404, cuerpo: { codigo: 'PERFIL_NO_ENCONTRADO' } })
    pantalla()

    expect(await screen.findByText(/No encontramos este Perfil/)).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(screen.getByRole('link', { name: 'Volver al Perfil' })).toBeInTheDocument()
  })

  it.each([
    ['personaje no numérico', '/perfil/la2/Jugador%20Uno-LAS/personaje/abc'],
    ['personaje con cero adelante', '/perfil/la2/Jugador%20Uno-LAS/personaje/0103'],
    ['personaje cero', '/perfil/la2/Jugador%20Uno-LAS/personaje/0'],
    ['personaje enorme', '/perfil/la2/Jugador%20Uno-LAS/personaje/123456'],
    ['región desconocida', '/perfil/xx9/Jugador%20Uno-LAS/personaje/103'],
    ['Riot ID inválido', '/perfil/la2/%3Cscript%3E/personaje/103'],
  ])('con %s muestra "no encontrada" sin pedir nada', async (_caso, ruta) => {
    const fetchMock = responder({ estado: 200, cuerpo: datos() })
    pantalla(ruta)
    expect(await screen.findByRole('heading', { name: 'Página no encontrada' })).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })
})

describe('enlace del historial al personaje', () => {
  it('cada fila enlaza a sus rasgos con el personaje de la fila y el Riot ID codificado, con nombre accesible', async () => {
    renderizar(
      <ol>
        <FilaPartida partida={partida({ campeonId: 62 })} jugador={{ nombre: 'Jugador Uno', etiqueta: 'LAS' }} region="la2" />
      </ol>,
    )

    const enlace = screen.getByRole('link', { name: 'Tu estilo con Campeón 62' })
    expect(enlace).toHaveAttribute('href', '/perfil/la2/Jugador%20Uno-LAS/personaje/62')
    // Ni el enlace dentro del botón que despliega la fila ni al revés.
    expect(screen.getByRole('button', { name: /^Detalle de la Partida/ })).not.toContainElement(enlace)
    enlace.focus()
    expect(enlace).toHaveFocus()
  })

  it('sin región ni jugador (otros usos de la fila) no hay enlace al personaje', () => {
    renderizar(
      <ol>
        <FilaPartida partida={partida()} />
      </ol>,
    )
    expect(screen.queryByRole('link', { name: /Tu estilo/ })).not.toBeInTheDocument()
  })
})
