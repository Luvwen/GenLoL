import { act, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes, useLocation } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { CLAVE_RECIENTES, leerRecientes } from '../recientes'
import { renderizar } from '../test-utils'
import { Busqueda } from './Busqueda'

function Destino() {
  const ubicacion = useLocation()
  return <p data-testid="destino">{decodeURIComponent(ubicacion.pathname)}</p>
}

function renderizarBusqueda(intervalo = 0) {
  return renderizar(
    <Routes>
      <Route path="/" element={<Busqueda intervaloMinimoMs={intervalo} />} />
      <Route path="/perfil/:region/:riotId" element={<Destino />} />
    </Routes>,
  )
}

const perfil = (region: string) => ({
  nombre: 'Jugador Uno',
  etiqueta: 'LAS',
  region,
  ultimaActualizacion: null,
  proximaActualizacion: null,
  historial: { items: [], pagina: 0, tamano: 20, hayMas: false },
})

function responder(estado: number, cuerpo: unknown, headers: Record<string, string> = {}) {
  const fetchMock = vi.fn(async (_url: string) => new Response(JSON.stringify(cuerpo), { status: estado, headers }))
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

describe('Búsqueda', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('con un Riot ID válido busca en la región elegida y abre el Perfil de la región real', async () => {
    const fetchMock = responder(200, perfil('la1'))
    renderizarBusqueda()

    await userEvent.type(screen.getByLabelText('Riot ID'), 'Jugador Uno#LAS')
    await userEvent.selectOptions(screen.getByLabelText('Región'), 'la2')
    await userEvent.click(screen.getByRole('button', { name: 'Buscar' }))

    expect(await screen.findByTestId('destino')).toHaveTextContent('/perfil/la1/Jugador Uno-LAS')
    expect(String(fetchMock.mock.calls[0][0])).toMatch(/\/perfiles\/la2\/Jugador%20Uno-LAS$/)
  })

  it('una búsqueda exitosa queda en recientes con la región real del Perfil', async () => {
    responder(200, perfil('la1'))
    renderizarBusqueda()

    await userEvent.type(screen.getByLabelText('Riot ID'), 'Jugador Uno#LAS{Enter}')

    expect(await screen.findByTestId('destino')).toBeInTheDocument()
    expect(leerRecientes()).toEqual([{ region: 'la1', nombre: 'Jugador Uno', tag: 'LAS' }])
  })

  it('una búsqueda con 404 no se guarda en recientes', async () => {
    responder(404, { codigo: 'PERFIL_NO_ENCONTRADO' })
    renderizarBusqueda()

    await userEvent.type(screen.getByLabelText('Riot ID'), 'Nadie Nunca#XYZ{Enter}')

    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(localStorage.getItem(CLAVE_RECIENTES)).toBeNull()
  })

  it('con Enter también busca', async () => {
    responder(200, perfil('la2'))
    renderizarBusqueda()

    await userEvent.type(screen.getByLabelText('Riot ID'), 'Jugador Uno#LAS{Enter}')

    expect(await screen.findByTestId('destino')).toBeInTheDocument()
  })

  it('un formato inválido avisa sin llamar a la API', async () => {
    const fetchMock = responder(200, perfil('la2'))
    renderizarBusqueda()

    await userEvent.type(screen.getByLabelText('Riot ID'), 'sin tag')
    await userEvent.click(screen.getByRole('button', { name: 'Buscar' }))

    expect(screen.getByLabelText('Riot ID')).toHaveAccessibleDescription(/Nombre#TAG/)
    expect(screen.getByLabelText('Riot ID')).toHaveAttribute('aria-invalid', 'true')
    expect(screen.getByLabelText('Riot ID')).toHaveFocus()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('un Perfil inexistente muestra el aviso de no encontrado', async () => {
    responder(404, { codigo: 'PERFIL_NO_ENCONTRADO' })
    renderizarBusqueda()

    await userEvent.type(screen.getByLabelText('Riot ID'), 'Nadie Nunca#XYZ')
    await userEvent.click(screen.getByRole('button', { name: 'Buscar' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('No encontramos ese Riot ID')
  })

  it('con 429 pide esperar los segundos del Retry-After', async () => {
    responder(429, { codigo: 'EN_ESPERA' }, { 'Retry-After': '30' })
    renderizarBusqueda()

    await userEvent.type(screen.getByLabelText('Riot ID'), 'Jugador Uno#LAS')
    await userEvent.click(screen.getByRole('button', { name: 'Buscar' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('30 segundos')
  })

  it('otro error permite reintentar', async () => {
    const fetchMock = responder(502, { codigo: 'RIOT_NO_DISPONIBLE' })
    renderizarBusqueda()

    await userEvent.type(screen.getByLabelText('Riot ID'), 'Jugador Uno#LAS')
    await userEvent.click(screen.getByRole('button', { name: 'Buscar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos completar la búsqueda')
    await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('no deja reenviar antes del intervalo mínimo aunque la respuesta sea inmediata', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    try {
      const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
      const fetchMock = responder(404, { codigo: 'PERFIL_NO_ENCONTRADO' })
      renderizarBusqueda(1000)

      await usuario.type(screen.getByLabelText('Riot ID'), 'Nadie Nunca#XYZ')
      await usuario.click(screen.getByRole('button', { name: 'Buscar' }))
      await screen.findByRole('alert')
      expect(screen.getByRole('button', { name: 'Buscar' })).toBeDisabled()
      await usuario.type(screen.getByLabelText('Riot ID'), '{Enter}')
      expect(fetchMock).toHaveBeenCalledOnce()

      await act(() => vi.advanceTimersByTimeAsync(1000))
      await usuario.click(screen.getByRole('button', { name: 'Buscar' }))
      expect(fetchMock).toHaveBeenCalledTimes(2)
    } finally {
      vi.useRealTimers()
    }
  })

  it('tras un 429 el botón queda bloqueado los segundos indicados', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    try {
      const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
      responder(429, { codigo: 'EN_ESPERA' }, { 'Retry-After': '30' })
      renderizarBusqueda(1000)

      await usuario.type(screen.getByLabelText('Riot ID'), 'Jugador Uno#LAS')
      await usuario.click(screen.getByRole('button', { name: 'Buscar' }))
      await screen.findByRole('alert')

      await act(() => vi.advanceTimersByTimeAsync(29_000))
      expect(screen.getByRole('button', { name: 'Buscar' })).toBeDisabled()
      await act(() => vi.advanceTimersByTimeAsync(1_000))
      expect(screen.getByRole('button', { name: 'Buscar' })).toBeEnabled()
    } finally {
      vi.useRealTimers()
    }
  })

  it('mientras busca, el botón queda ocupado y no se manda dos veces', async () => {
    let liberar: (r: Response) => void = () => {}
    const fetchMock = vi.fn(() => new Promise<Response>((r) => (liberar = r)))
    vi.stubGlobal('fetch', fetchMock)
    renderizarBusqueda()

    await userEvent.type(screen.getByLabelText('Riot ID'), 'Jugador Uno#LAS')
    await userEvent.click(screen.getByRole('button', { name: 'Buscar' }))
    await userEvent.type(screen.getByLabelText('Riot ID'), '{Enter}')

    expect(screen.getByRole('button', { name: 'Buscar' })).toBeDisabled()
    expect(screen.getByText(/primera vez/)).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledOnce()
    liberar(new Response(JSON.stringify(perfil('la2')), { status: 200 }))
    expect(await screen.findByTestId('destino')).toBeInTheDocument()
  })
})
