import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, apiGet, RESPUESTA_INVALIDA, SIN_CONEXION, segmento } from './cliente'

describe('cliente de la API', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('devuelve el JSON de una respuesta exitosa', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ ok: 1 }), { status: 200 })))

    await expect(apiGet<{ ok: number }>('/algo')).resolves.toEqual({ ok: 1 })
  })

  it('convierte problem+json en ApiError con codigo y Retry-After', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(
        async () =>
          new Response(JSON.stringify({ status: 502, codigo: 'RIOT_NO_DISPONIBLE' }), {
            status: 502,
            headers: { 'Retry-After': '60', 'Content-Type': 'application/problem+json' },
          }),
      ),
    )

    const error = await apiGet('/algo').catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ estado: 502, codigo: 'RIOT_NO_DISPONIBLE', reintentarEnSegundos: 60 })
  })

  it('sin respuesta del servidor da SIN_CONEXION', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => Promise.reject(new TypeError('network'))))

    await expect(apiGet('/algo')).rejects.toMatchObject({ estado: 0, codigo: SIN_CONEXION })
  })

  it('un OK con cuerpo que no es JSON da RESPUESTA_INVALIDA', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response('<html>proxy</html>', { status: 200 })))

    await expect(apiGet('/algo')).rejects.toMatchObject({ estado: 200, codigo: RESPUESTA_INVALIDA })
  })

  it('abortar no se confunde con falta de conexión', async () => {
    const controller = new AbortController()
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        controller.abort()
        throw new DOMException('aborted', 'AbortError')
      }),
    )

    const error = await apiGet('/algo', controller.signal).catch((e: unknown) => e)

    expect(error).not.toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ name: 'AbortError' })
  })

  it('codifica los segmentos de ruta', () => {
    expect(segmento('Ñandú #1/2')).toBe('%C3%91and%C3%BA%20%231%2F2')
  })
})
