import { act, fireEvent, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { cargarCatalogo, reiniciarCatalogo, type Catalogo } from '../api/dataDragon'
import { ProveedorCampeones } from '../componentes/Campeon'
import { Pestanas } from '../componentes/Pestanas'
import { SelectorIdioma } from '../componentes/SelectorIdioma'
import { ProveedorIdioma, type Idioma } from '../i18n/idioma'
import { renderizar } from '../test-utils'
import { Campeones } from './Campeones'

const imagen = (nombre: string) => `https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/${nombre}.png`
const catalogo = (entradas: [number, string][]): Catalogo =>
  new Map(entradas.map(([id, nombre]) => [id, { nombre, imagen: imagen(String(id)) }]))

// En desorden a propósito (la grilla ordena por nombre, no por id ni por llegada).
const CAMPEONES = catalogo([
  [20, 'Nunu y Willump'],
  [103, 'Ahri'],
  [266, 'Aatrox'],
  [136, 'Aurelion Sol'],
])

/** Con router de datos, como en la app. */
function montar(cargar: (idioma: Idioma) => Promise<Catalogo> = async () => CAMPEONES) {
  const router = createMemoryRouter([{ path: '/campeones', element: <Campeones /> }], { initialEntries: ['/campeones'] })
  return render(
    <ProveedorIdioma>
      <ProveedorCampeones cargar={cargar}>
        <SelectorIdioma />
        <RouterProvider router={router} />
      </ProveedorCampeones>
    </ProveedorIdioma>,
  )
}

const celdas = () => within(screen.getByRole('list')).getAllByRole('listitem')
const nombres = () => celdas().map((c) => c.textContent)
const enIngles = () => userEvent.click(screen.getByRole('button', { name: /^EN/ }))

describe('página de campeones (KAN-109)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    reiniciarCatalogo()
  })

  it('muestra todos los campeones en una lista, ordenados por nombre', async () => {
    montar()
    await screen.findByRole('list')
    expect(nombres()).toEqual(['Aatrox', 'Ahri', 'Aurelion Sol', 'Nunu y Willump'])
    expect(screen.getByRole('heading', { level: 1, name: 'Campeones' })).toBeInTheDocument()
    expect(screen.getByRole('tabpanel', { name: 'Campeones' })).toContainElement(screen.getByRole('list'))
  })

  it('cada celda tiene ícono decorativo diferido y es un enlace a las estadísticas del campeón', async () => {
    montar()
    await screen.findByRole('list')
    const img = celdas()[0].querySelector('img')!
    expect(img).toHaveAttribute('src', imagen('266'))
    expect(img).toHaveAttribute('alt', '')
    expect(img).toHaveAttribute('loading', 'lazy')
    expect(img).toHaveAttribute('width', '96')
    expect(img).toHaveAttribute('height', '96')
    expect(img).toHaveAttribute('referrerpolicy', 'no-referrer')
    const panel = screen.getByRole('tabpanel')
    const enlace = within(celdas()[0]).getByRole('link', { name: 'Aatrox' })
    expect(enlace).toHaveClass('celda-campeon')
    expect(enlace).toHaveAttribute('href', '/campeones/266')
    expect(within(panel).getAllByRole('link')).toHaveLength(4)
    expect(within(panel).queryByRole('button')).not.toBeInTheDocument()
  })

  it('un ícono roto deja un marcador y conserva el nombre', async () => {
    montar()
    await screen.findByRole('list')
    fireEvent.error(celdas()[0].querySelector('img')!)
    expect(celdas()[0].querySelector('img')).toBeNull()
    expect(within(celdas()[0]).getByTestId('campeon-marcador')).toHaveClass('celda-campeon__imagen')
    expect(celdas()[0]).toHaveTextContent('Aatrox')
  })

  it('mientras carga se ven el título, las pestañas y la carga', () => {
    montar(() => new Promise<Catalogo>(() => {}))
    expect(screen.getByRole('heading', { level: 1, name: 'Campeones' })).toBeInTheDocument()
    expect(screen.getByRole('tablist', { name: 'Vistas de campeones' })).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Cargando…')
    expect(screen.queryByRole('list')).not.toBeInTheDocument()
  })

  it('si Data Dragon falla muestra el error, y Reintentar vuelve a pedirlo de verdad', async () => {
    let caido = true
    const pedido = vi.fn(async (url: string) => {
      if (caido) return new Response('', { status: 503 })
      return url.endsWith('versions.json')
        ? new Response(JSON.stringify(['26.23.1']))
        : new Response(JSON.stringify({ data: { Ahri: { key: '103', id: 'Ahri', name: 'Ahri' } } }))
    })
    vi.stubGlobal('fetch', pedido)
    // El cargador real, con su caché.
    montar(cargarCatalogo)

    expect(await screen.findByRole('alert')).toHaveTextContent('Algo salió mal')
    expect(screen.getByRole('heading', { level: 1, name: 'Campeones' })).toBeInTheDocument()
    expect(screen.getByRole('tablist')).toBeInTheDocument()
    caido = false
    await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByRole('list')).toHaveTextContent('Ahri')
    expect(pedido).toHaveBeenCalledTimes(3)
  })

  it('al reintentar vuelve a mostrar la carga', async () => {
    const cargar = vi
      .fn<(idioma: Idioma) => Promise<Catalogo>>()
      .mockRejectedValueOnce(new Error('caído'))
      .mockReturnValue(new Promise(() => {}))
    montar(cargar)
    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar' }))
    expect(screen.getByRole('status')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(cargar).toHaveBeenCalledTimes(2)
  })

  it('el error de un idioma no queda al pasar a otro ni al volver', async () => {
    let pedidosEs = 0
    montar((idioma) => {
      if (idioma === 'en') return new Promise(() => {})
      return pedidosEs++ === 0 ? Promise.reject(new Error('caído')) : new Promise(() => {})
    })
    await screen.findByRole('alert')
    await enIngles()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Loading…')
    await userEvent.click(screen.getByRole('button', { name: /^ES/ }))
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Cargando…')
  })

  it('ignora la respuesta de un idioma que ya no está activo', async () => {
    let resolverEs!: (c: Catalogo) => void
    montar((idioma) =>
      idioma === 'es' ? new Promise((r) => (resolverEs = r)) : Promise.resolve(catalogo([[103, 'Ahri EN']])),
    )
    await enIngles()
    await screen.findByText('Ahri EN')
    await act(async () => resolverEs(CAMPEONES))
    expect(nombres()).toEqual(['Ahri EN'])
  })

  it('en inglés traduce los textos y ordena los nombres de ese idioma', async () => {
    montar(async (idioma) => (idioma === 'en' ? catalogo([[20, 'Nunu & Willump'], [103, 'Ahri']]) : CAMPEONES))
    await screen.findByRole('list')
    await enIngles()
    expect(await screen.findByRole('heading', { level: 1, name: 'Champions' })).toBeInTheDocument()
    expect(screen.getByText('Every League of Legends champion.')).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Leaderboard Coming soon' })).toBeDisabled()
    await screen.findByText('Nunu & Willump')
    expect(nombres()).toEqual(['Ahri', 'Nunu & Willump'])
  })

  it('la pestaña Leaderboard está deshabilitada, dice Próximamente y el clic no hace nada', async () => {
    montar()
    await screen.findByRole('list')
    const activa = screen.getByRole('tab', { name: 'Campeones' })
    const proxima = screen.getByRole('tab', { name: 'Leaderboard Próximamente' })
    expect(proxima).toBeDisabled()
    expect(proxima).toHaveAttribute('aria-disabled', 'true')
    expect(proxima).not.toHaveAttribute('aria-controls')
    await userEvent.click(proxima)
    expect(activa).toHaveAttribute('aria-selected', 'true')
    expect(proxima).toHaveAttribute('aria-selected', 'false')
    expect(screen.getByRole('list')).toBeInTheDocument()
  })

  it('flechas, Inicio y Fin no van a la pestaña deshabilitada', async () => {
    montar()
    const activa = screen.getByRole('tab', { name: 'Campeones' })
    activa.focus()
    for (const tecla of ['{ArrowRight}', '{ArrowLeft}', '{End}', '{Home}']) {
      await userEvent.keyboard(tecla)
      expect(activa).toHaveFocus()
      expect(activa).toHaveAttribute('aria-selected', 'true')
    }
  })

  it('el teclado saltea una deshabilitada en el medio y al final', async () => {
    function Barra() {
      const [activa, setActiva] = useState(0)
      const pestanas = ['Uno', 'Dos', 'Tres', 'Cuatro'].map((texto, i) => ({ id: texto, texto, deshabilitada: i % 2 === 1 }))
      return <Pestanas etiqueta="Vistas" pestanas={pestanas} activa={activa} onCambio={setActiva} idPanel="panel" />
    }
    renderizar(<Barra />)
    const tab = (name: string) => screen.getByRole('tab', { name })
    tab('Uno').focus()
    await userEvent.keyboard('{ArrowRight}')
    expect(tab('Tres')).toHaveFocus()
    await userEvent.keyboard('{ArrowRight}')
    expect(tab('Uno')).toHaveFocus()
    await userEvent.keyboard('{End}')
    expect(tab('Tres')).toHaveFocus()
    await userEvent.keyboard('{Home}')
    expect(tab('Uno')).toHaveFocus()
    await userEvent.keyboard('{ArrowLeft}')
    expect(tab('Tres')).toHaveFocus()
    expect(tab('Tres')).toHaveAttribute('aria-selected', 'true')
  })
})
