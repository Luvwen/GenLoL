import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes, useLocation } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { en } from '../i18n/en'
import { es } from '../i18n/es'
import { CLAVE_RECIENTES, guardarReciente } from '../recientes'
import { renderizar } from '../test-utils'
import { Inicio } from './Inicio'

function Destino() {
  const ubicacion = useLocation()
  return <p data-testid="destino">{decodeURIComponent(ubicacion.pathname)}</p>
}

function renderizarInicio() {
  return renderizar(
    <Routes>
      <Route path="/" element={<Inicio />} />
      <Route path="/perfil/:region/:riotId" element={<Destino />} />
    </Routes>,
  )
}

describe('Inicio', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('sin búsquedas recientes no muestra la lista', () => {
    renderizarInicio()

    expect(screen.queryByRole('heading', { name: es['recientes.titulo'] })).not.toBeInTheDocument()
  })

  it('con localStorage corrupto no muestra la lista y la página funciona', () => {
    localStorage.setItem(CLAVE_RECIENTES, '{')
    renderizarInicio()

    expect(screen.queryByRole('heading', { name: es['recientes.titulo'] })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Buscar' })).toBeInTheDocument()
  })

  it('sin localStorage disponible no muestra la lista y la página funciona', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new DOMException('bloqueado', 'SecurityError')
    })
    renderizarInicio()

    // Sin almacenamiento tampoco se lee el idioma guardado: vale cualquiera de los dos.
    expect(screen.queryByRole('heading', { name: new RegExp(`${es['recientes.titulo']}|${en['recientes.titulo']}`) })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: new RegExp(`^(${es['busqueda.buscar']}|${en['busqueda.buscar']})$`) })).toBeEnabled()
    expect(screen.getByRole('region', { name: new RegExp(`${es['nota.titulo']}|${en['nota.titulo']}`) })).toBeInTheDocument()
  })

  it('muestra las recientes como texto, la más nueva primero, y el clic lleva al Perfil', async () => {
    guardarReciente({ region: 'la2', nombre: 'Jugador Uno', tag: 'LAS' })
    guardarReciente({ region: 'na1', nombre: 'Jugador Dos', tag: 'NA1' })
    renderizarInicio()

    const lista = within(screen.getByRole('list'))
    const enlaces = lista.getAllByRole('link')
    expect(enlaces.map((e) => e.textContent)).toEqual(['Jugador Dos#NA1NA · Norteamérica', 'Jugador Uno#LASLAS · Latinoamérica Sur'])

    await userEvent.click(enlaces[1])

    expect(await screen.findByTestId('destino')).toHaveTextContent('/perfil/la2/Jugador Uno-LAS')
  })

  it('el botón de borrar vacía la lista y la clave', async () => {
    guardarReciente({ region: 'la2', nombre: 'Jugador Uno', tag: 'LAS' })
    renderizarInicio()

    await userEvent.click(screen.getByRole('button', { name: es['recientes.borrar'] }))

    expect(screen.queryByRole('heading', { name: es['recientes.titulo'] })).not.toBeInTheDocument()
    expect(localStorage.getItem(CLAVE_RECIENTES)).toBeNull()
  })

  it('"Qué es la Nota" muestra el ejemplo de Desglose en español', () => {
    renderizarInicio()

    const seccion = screen.getByRole('region', { name: es['nota.titulo'] })
    expect(within(seccion).getByText(es['nota.ejemplo'])).toBeInTheDocument()
    expect(within(seccion).getByText('Nota 7,8')).toBeInTheDocument()
    expect(within(seccion).getByText(es['metrica.KDA'])).toBeInTheDocument()
  })

  it('"Qué es la Nota" muestra el ejemplo de Desglose en inglés', () => {
    localStorage.setItem('genlol.idioma', 'en')
    renderizarInicio()

    const seccion = screen.getByRole('region', { name: en['nota.titulo'] })
    expect(within(seccion).getByText(en['nota.ejemplo'])).toBeInTheDocument()
    expect(within(seccion).getByText('Score 7.8')).toBeInTheDocument()
    expect(within(seccion).getByText(en['metrica.KDA'])).toBeInTheDocument()
  })
})
