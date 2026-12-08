import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from './App'

const NO_RETRIES: readonly number[] = []

function mockFetch(impl: () => Promise<Response>) {
  vi.stubGlobal('fetch', vi.fn(impl))
}

describe('App', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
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
})
