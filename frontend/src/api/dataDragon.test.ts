import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cargarCatalogo, cargarVersion, DATA_DRAGON, reiniciarCatalogo, urlIcono } from './dataDragon'

const CHAMPION = {
  data: {
    Ahri: { key: '103', id: 'Ahri', name: 'Ahri' },
    MonkeyKing: { key: '62', id: 'MonkeyKing', name: 'Wukong' },
  },
}

const json = (cuerpo: unknown, status = 200) => new Response(JSON.stringify(cuerpo), { status })

/** Data Dragon simulado: versions.json y champion.json según la URL. */
function simular({ versiones = ['26.23.1', '26.22.1'] as unknown, campeones = CHAMPION as unknown } = {}) {
  const fetchMock = vi.fn(async (url: string) => (url.endsWith('/api/versions.json') ? json(versiones) : json(campeones)))
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

describe('catálogo de Data Dragon', () => {
  beforeEach(() => reiniciarCatalogo())
  afterEach(() => vi.unstubAllGlobals())

  it('usa la última versión y arma nombre e imagen por id numérico', async () => {
    const fetchMock = simular()

    const catalogo = await cargarCatalogo('es')

    expect(fetchMock.mock.calls[0][0]).toBe(`${DATA_DRAGON}/api/versions.json`)
    expect(fetchMock.mock.calls[1][0]).toBe(`${DATA_DRAGON}/cdn/26.23.1/data/es_MX/champion.json`)
    expect(catalogo.get(62)).toEqual({ nombre: 'Wukong', imagen: `${DATA_DRAGON}/cdn/26.23.1/img/champion/MonkeyKing.png` })
    expect(catalogo.get(103)?.nombre).toBe('Ahri')
  })

  it('pide el idioma de la interfaz', async () => {
    const fetchMock = simular()
    await cargarCatalogo('en')
    expect(fetchMock.mock.calls[1][0]).toBe(`${DATA_DRAGON}/cdn/26.23.1/data/en_US/champion.json`)
  })

  it('pide sin cookies ni Referer', async () => {
    const fetchMock = simular()
    await cargarCatalogo('es')
    for (const [, opciones] of fetchMock.mock.calls as unknown as [string, RequestInit][]) {
      expect(opciones).toMatchObject({ credentials: 'omit', referrerPolicy: 'no-referrer' })
    }
  })

  it('una segunda llamada usa la caché en memoria, sin otro fetch', async () => {
    const fetchMock = simular()
    await cargarCatalogo('es')
    await cargarCatalogo('es')
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('llamadas simultáneas comparten una sola petición', async () => {
    const fetchMock = simular()
    const [a, b] = await Promise.all([cargarCatalogo('es'), cargarCatalogo('es')])
    expect(a).toBe(b)
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('al recargar usa localStorage dentro de las 24 h y lo descarta después', async () => {
    const fetchMock = simular()
    const ahora = 1_000_000_000_000
    await cargarCatalogo('es', () => ahora)

    reiniciarCatalogo()
    const deCache = await cargarCatalogo('es', () => ahora + 23 * 3_600_000)
    expect(deCache.get(62)?.nombre).toBe('Wukong')
    expect(fetchMock).toHaveBeenCalledTimes(2)

    reiniciarCatalogo()
    await cargarCatalogo('es', () => ahora + 25 * 3_600_000)
    expect(fetchMock).toHaveBeenCalledTimes(4)
  })

  it('descarta una caché local adulterada', async () => {
    localStorage.setItem(
      'genlol.ddragon.es',
      JSON.stringify({ version: '../evil', guardado: Date.now(), campeones: [[62, 'MonkeyKing', 'Wukong']] }),
    )
    const fetchMock = simular()
    const catalogo = await cargarCatalogo('es')
    expect(fetchMock).toHaveBeenCalled()
    expect(catalogo.get(62)?.imagen).toContain('/cdn/26.23.1/')
  })

  it('revalida la caché local con las mismas reglas que la descarga', async () => {
    localStorage.setItem(
      'genlol.ddragon.es',
      JSON.stringify({ version: '26.23.1', guardado: Date.now(), campeones: [[-1, 'Annie', 'Annie'], [2, 'Olaf', '   '], [62, 'MonkeyKing', 'Wukong']] }),
    )
    const fetchMock = simular()
    const catalogo = await cargarCatalogo('es')
    expect(fetchMock).not.toHaveBeenCalled()
    expect([...catalogo.keys()]).toEqual([62])
  })

  it.each([['../evil'], ['1.0.0"><script>'], [42], ['']])('rechaza una versión inválida (%s)', async (version) => {
    const fetchMock = simular({ versiones: [version] })
    await expect(cargarCatalogo('es')).rejects.toThrow()
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('ignora entradas con id o clave inválidos y conserva las buenas', async () => {
    simular({
      campeones: {
        data: {
          a: { key: '1', id: '../x', name: 'Malo' },
          b: { key: 'uno', id: 'Annie', name: 'Annie' },
          c: { key: '2', id: 'Olaf', name: '' },
          d: { key: '103', id: 'Ahri', name: 'Ahri' },
        },
      },
    })
    const catalogo = await cargarCatalogo('es')
    expect([...catalogo.keys()]).toEqual([103])
  })

  it('falla con una respuesta malformada o un error HTTP, sin cachear el error', async () => {
    simular({ campeones: { nada: true } })
    await expect(cargarCatalogo('es')).rejects.toThrow()

    vi.stubGlobal('fetch', vi.fn(async () => json({}, 503)))
    await expect(cargarCatalogo('es')).rejects.toThrow()

    simular()
    expect((await cargarCatalogo('es')).get(103)?.nombre).toBe('Ahri')
  })

  it('falla si la red no responde', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => Promise.reject(new TypeError('network'))))
    await expect(cargarCatalogo('es')).rejects.toThrow()
  })
})

describe('ícono de invocador', () => {
  beforeEach(() => reiniciarCatalogo())
  afterEach(() => vi.unstubAllGlobals())

  it('la versión sale del catálogo, sin peticiones extra', async () => {
    const fetchMock = simular()
    await cargarCatalogo('es')

    expect(await cargarVersion('es')).toBe('26.23.1')
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('la URL solo se arma con un entero acotado y una versión válida', () => {
    expect(urlIcono('26.23.1', 4568)).toBe(`${DATA_DRAGON}/cdn/26.23.1/img/profileicon/4568.png`)
    expect(urlIcono('26.23.1', 0)).not.toBeNull()
    for (const id of [-1, 1.5, 100_001, Number.NaN, '4568', null, undefined]) {
      expect(urlIcono('26.23.1', id)).toBeNull()
    }
    for (const version of ['latest', '../26.23.1', '26.23', null]) {
      expect(urlIcono(version, 1)).toBeNull()
    }
  })
})
