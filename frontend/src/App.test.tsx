import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { reiniciarCatalogo } from './api/dataDragon'
import App from './App'

const NO_RETRIES: readonly number[] = []

function mockFetch(impl: () => Promise<Response>) {
  vi.stubGlobal('fetch', vi.fn(impl))
}

describe('App', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    reiniciarCatalogo()
    localStorage.clear()
    window.history.pushState({}, '', '/')
  })

  it('muestra la marca y la API conectada cuando /health responde UP', async () => {
    mockFetch(async () => new Response(JSON.stringify({ status: 'UP' }), { status: 200 }))

    render(<App retryDelaysMs={NO_RETRIES} />)

    expect(screen.getByRole('heading', { name: 'GenLoL' })).toBeInTheDocument()
    expect(await screen.findByText('Conectada')).toBeInTheDocument()
  })

  it('muestra la API sin conexión cuando la llamada falla', async () => {
    mockFetch(async () => {
      throw new TypeError('network error')
    })

    render(<App retryDelaysMs={NO_RETRIES} />)

    expect(await screen.findByText('Sin conexión')).toBeInTheDocument()
  })

  it('la ruta /campeones es diferida y muestra la grilla dentro del layout (KAN-109)', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (url.endsWith('versions.json')) return new Response(JSON.stringify(['26.23.1']))
        if (url.endsWith('champion.json'))
          return new Response(JSON.stringify({ data: { Ahri: { key: '103', id: 'Ahri', name: 'Ahri' } } }))
        return new Response(JSON.stringify({ status: 'UP' }))
      }),
    )
    window.history.pushState({}, '', '/campeones')

    render(<App retryDelaysMs={NO_RETRIES} />)

    // Antes de que llegue el código de la página: el layout y la carga, sin su título.
    expect(screen.getByRole('link', { name: 'GenLoL' })).toBeInTheDocument()
    expect(screen.getByText('Cargando…')).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Campeones' })).not.toBeInTheDocument()
    expect(await screen.findByRole('heading', { level: 1, name: 'Campeones' })).toBeInTheDocument()
    expect(await screen.findByText('Ahri')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Campeones' })).toHaveAttribute('aria-current', 'page')
  })

  it.each([
    ['es', 'Cargando…', 'Política de privacidad'],
    ['en', 'Loading…', 'Privacy policy'],
  ])('una ruta perezosa muestra la carga accesible (%s) y después la página (KAN-63)', async (idioma, cargando, titulo) => {
    localStorage.setItem('genlol.idioma', idioma)
    mockFetch(async () => new Response(JSON.stringify({ status: 'UP' }), { status: 200 }))
    window.history.pushState({}, '', '/privacidad')

    render(<App retryDelaysMs={NO_RETRIES} />)

    // El layout ya está; en el lugar de la página, la carga mientras llega su código.
    expect(screen.getByRole('link', { name: 'GenLoL' })).toBeInTheDocument()
    expect(screen.getByText(cargando).closest('[role="status"]')).toBeInTheDocument()
    expect(await screen.findByRole('heading', { level: 1, name: titulo })).toBeInTheDocument()
    expect(screen.queryByText(cargando)).not.toBeInTheDocument()
  })
})
