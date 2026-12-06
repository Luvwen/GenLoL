import { afterEach, describe, expect, it, vi } from 'vitest'
import { fetchApiStatus } from './health'

const up = () => new Response(JSON.stringify({ status: 'UP' }), { status: 200 })
const unavailable = () => new Response('', { status: 503 })

describe('fetchApiStatus', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('reintenta mientras la API despierta y termina en up', async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(unavailable()).mockResolvedValueOnce(unavailable()).mockResolvedValue(up())
    vi.stubGlobal('fetch', fetchMock)

    expect(await fetchApiStatus(undefined, [0, 0, 0])).toBe('up')
    expect(fetchMock).toHaveBeenCalledTimes(3)
  })

  it('devuelve down cuando se agotan los reintentos', async () => {
    const fetchMock = vi.fn().mockImplementation(async () => unavailable())
    vi.stubGlobal('fetch', fetchMock)

    expect(await fetchApiStatus(undefined, [0, 0])).toBe('down')
    expect(fetchMock).toHaveBeenCalledTimes(3)
  })
})
