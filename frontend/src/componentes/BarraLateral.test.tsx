import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { CLAVE_BARRA_COLAPSADA } from '../barraLateral'
import { Layout } from '../Layout'
import { ProveedorIdioma } from '../i18n/idioma'

function montar(ruta = '/') {
  vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ status: 'UP' }), { status: 200 })))
  const router = createMemoryRouter(
    [
      {
        element: <Layout retryDelaysMs={[]} />,
        children: [
          { index: true, element: <h1>Inicio</h1> },
          { path: 'leaderboard', element: <h1>Tabla</h1> },
          { path: 'campeones/:campeon?', element: <h1>Grilla</h1> },
          { path: 'perfil/:region/:riotId', element: <h1>Perfil</h1> },
        ],
      },
    ],
    { initialEntries: [ruta] },
  )
  return render(
    <ProveedorIdioma>
      <RouterProvider router={router} />
    </ProveedorIdioma>,
  )
}

const menu = () => screen.getByRole('navigation', { name: 'Navegación principal' })

describe('BarraLateral (KAN-88)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    localStorage.clear()
    document.documentElement.lang = ''
  })

  it('muestra Buscar, Campeones y Leaderboard con sus enlaces, en ese orden', () => {
    localStorage.setItem('genlol.idioma', 'es')
    montar()
    expect(within(menu()).getByRole('link', { name: 'Buscar' })).toHaveAttribute('href', '/')
    expect(within(menu()).getByRole('link', { name: 'Leaderboard' })).toHaveAttribute('href', '/leaderboard')
    expect(within(menu()).getByRole('link', { name: 'Campeones' })).toHaveAttribute('href', '/campeones')
    expect(within(menu()).getAllByRole('link').map((e) => e.textContent)).toEqual(['Buscar', 'Campeones', 'Leaderboard'])
  })

  it.each(['/campeones', '/campeones/103'])('marca Campeones activo en %s (KAN-109)', (ruta) => {
    localStorage.setItem('genlol.idioma', 'es')
    montar(ruta)
    expect(within(menu()).getByRole('link', { name: 'Campeones' })).toHaveAttribute('aria-current', 'page')
    expect(within(menu()).getByRole('link', { name: 'Buscar' })).not.toHaveAttribute('aria-current')
    expect(within(menu()).getByRole('link', { name: 'Leaderboard' })).not.toHaveAttribute('aria-current')
  })

  it('colapsa y expande, persiste un booleano y lo recupera', async () => {
    localStorage.setItem('genlol.idioma', 'es')
    const usuario = userEvent.setup()
    const { unmount } = montar()
    const boton = screen.getByRole('button', { name: 'Contraer menú' })
    expect(boton).toHaveAttribute('aria-expanded', 'true')
    await usuario.click(boton)
    expect(screen.getByRole('button', { name: 'Expandir menú' })).toHaveAttribute('aria-expanded', 'false')
    expect(localStorage.getItem(CLAVE_BARRA_COLAPSADA)).toBe('true')
    unmount()

    montar()
    const guardado = screen.getByRole('button', { name: 'Expandir menú' })
    expect(guardado).toHaveAttribute('aria-expanded', 'false')
    await usuario.click(guardado)
    expect(localStorage.getItem(CLAVE_BARRA_COLAPSADA)).toBe('false')
  })

  it('un valor guardado inválido se toma como expandido', () => {
    localStorage.setItem('genlol.idioma', 'es')
    localStorage.setItem(CLAVE_BARRA_COLAPSADA, '{"x":1}')
    montar()
    expect(screen.getByRole('button', { name: 'Contraer menú' })).toHaveAttribute('aria-expanded', 'true')
  })

  it('la hamburguesa abre y cierra el panel', async () => {
    localStorage.setItem('genlol.idioma', 'es')
    const usuario = userEvent.setup()
    montar()
    const hamburguesa = screen.getByRole('button', { name: 'Abrir menú' })
    expect(hamburguesa).toHaveAttribute('aria-expanded', 'false')
    await usuario.click(hamburguesa)
    expect(hamburguesa).toHaveAttribute('aria-expanded', 'true')
    expect(document.querySelector('.barra-lateral')).toHaveClass('barra-lateral--abierta')
    // Con el panel abierto, el resto de la página queda inerte (el Tab no se escapa del panel).
    expect(document.querySelector('.layout__principal')).toHaveAttribute('inert')
    await usuario.click(screen.getByRole('button', { name: 'Cerrar menú' }))
    expect(document.querySelector('.barra-lateral')).not.toHaveClass('barra-lateral--abierta')
    expect(document.querySelector('.layout__principal')).not.toHaveAttribute('inert')
    expect(hamburguesa).toHaveFocus()
  })

  it('marca el ítem activo según la ruta', () => {
    localStorage.setItem('genlol.idioma', 'es')
    montar('/leaderboard')
    expect(within(menu()).getByRole('link', { name: 'Leaderboard' })).toHaveAttribute('aria-current', 'page')
    expect(within(menu()).getByRole('link', { name: 'Buscar' })).not.toHaveAttribute('aria-current')
  })

  it('marca Leaderboard activo también con barra final', () => {
    localStorage.setItem('genlol.idioma', 'es')
    montar('/leaderboard/')
    expect(within(menu()).getByRole('link', { name: 'Leaderboard' })).toHaveAttribute('aria-current', 'page')
  })

  it('el perfil mantiene activo Buscar', () => {
    localStorage.setItem('genlol.idioma', 'es')
    montar('/perfil/las/Faker-KR1')
    expect(within(menu()).getByRole('link', { name: 'Buscar' })).toHaveAttribute('aria-current', 'page')
  })

  it('muestra los textos en inglés', () => {
    localStorage.setItem('genlol.idioma', 'en')
    montar()
    expect(screen.getByRole('navigation', { name: 'Main navigation' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Search' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Collapse menu' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Open menu' })).toBeInTheDocument()
  })

  it('teclado: foco al primer enlace al abrir, Enter navega y Escape devuelve el foco', async () => {
    localStorage.setItem('genlol.idioma', 'es')
    const usuario = userEvent.setup()
    montar()
    const hamburguesa = screen.getByRole('button', { name: 'Abrir menú' })
    await usuario.click(hamburguesa)
    expect(within(menu()).getByRole('link', { name: 'Buscar' })).toHaveFocus()
    await usuario.keyboard('{Escape}')
    expect(screen.getByRole('button', { name: 'Abrir menú' })).toHaveFocus()
    expect(document.querySelector('.barra-lateral')).not.toHaveClass('barra-lateral--abierta')

    await usuario.click(screen.getByRole('button', { name: 'Abrir menú' }))
    await usuario.tab()
    expect(within(menu()).getByRole('link', { name: 'Campeones' })).toHaveFocus()
    await usuario.tab()
    expect(within(menu()).getByRole('link', { name: 'Leaderboard' })).toHaveFocus()
    await usuario.keyboard('{Enter}')
    expect(await screen.findByRole('heading', { name: 'Tabla' })).toBeInTheDocument()
    expect(document.querySelector('.barra-lateral')).not.toHaveClass('barra-lateral--abierta')
  })
})
