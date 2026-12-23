import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import { reiniciarCatalogo, reiniciarRecursos } from './api/dataDragon'
import { estadisticas } from './test-campeones'

describe('ruta diferida del campeón en la app (KAN-110)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    reiniciarCatalogo()
    reiniciarRecursos()
    localStorage.clear()
    window.history.pushState({}, '', '/')
  })

  it('entrando directo por la URL carga la página con sus filtros', async () => {
    const pedidos: string[] = []
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (url.startsWith('https://ddragon.')) return new Response('', { status: 503 })
        if (url.includes('/estadisticas')) {
          pedidos.push(url)
          return new Response(JSON.stringify(estadisticas()))
        }
        return new Response(JSON.stringify({ status: 'UP' }))
      }),
    )
    window.history.pushState({}, '', '/campeones/103?tier=GOLD')

    render(<App retryDelaysMs={[]} />)

    expect(await screen.findByRole('region', { name: /Runas|Runes/ })).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1, name: /103/ })).toBeInTheDocument()
    expect(pedidos).toEqual([expect.stringMatching(/\/campeones\/103\/estadisticas\?tier=GOLD$/)])
    // El layout sigue alrededor.
    expect(screen.getByRole('link', { name: 'GenLoL' })).toBeInTheDocument()
  })
})
