import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from './App'

// Simula que el código de la página legal no llegó (red caída o un deploy nuevo cambió los archivos).
vi.mock('./legal/DocumentoLegal', () => {
  throw new Error('chunk no disponible')
})

describe('fallo al cargar una ruta perezosa (KAN-63)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    window.history.pushState({}, '', '/')
  })

  it('muestra el error genérico con Reintentar dentro del layout, no una pantalla en blanco', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ status: 'UP' }), { status: 200 })))
    window.history.pushState({}, '', '/privacidad')

    render(<App retryDelaysMs={[]} />)

    const alerta = await screen.findByRole('alert')
    expect(alerta).toHaveTextContent('Algo salió mal')
    expect(alerta).not.toHaveTextContent('chunk no disponible')
    expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument()
    // El layout (cabecera con la marca) sigue en pantalla.
    expect(screen.getByRole('link', { name: 'GenLoL' })).toBeInTheDocument()
  })

})
