import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  cargarCatalogo,
  cargarHabilidades,
  cargarRecursos,
  cargarVersion,
  DATA_DRAGON,
  reiniciarCatalogo,
  reiniciarHabilidades,
  reiniciarRecursos,
  urlIcono,
} from './dataDragon'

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

describe('ítems, hechizos y runas (KAN-48)', () => {
  const ITEMS = {
    data: {
      '3089': { name: 'Sombrero', image: { full: '3089.png' } },
      '1': { name: 'Escapada', image: { full: '../../evil.png' } },
      '2': { name: 'Externo', image: { full: 'https://evil.example/x.png' } },
      '3': { name: '', image: { full: '3.png' } },
      abc: { name: 'Sin id', image: { full: 'abc.png' } },
    },
  }
  const HECHIZOS = {
    data: {
      SummonerFlash: { key: '4', name: 'Destello', image: { full: 'SummonerFlash.png' } },
      Raro: { key: 'x', name: 'Raro', image: { full: 'Raro.png' } },
      Barra: { key: '5', name: 'Barra', image: { full: '/abs.png' } },
    },
  }
  const RUNAS = [
    {
      id: 8100,
      name: 'Dominación',
      icon: 'perk-images/Styles/7200_Domination.png',
      slots: [{ runes: [{ id: 8112, name: 'Electrocutar', icon: 'perk-images/Styles/Domination/Electrocute/Electrocute.png' }] }],
    },
    { id: 8300, name: 'Inspiración', icon: 'perk-images//doble.png', slots: 'nada' },
  ]

  function simularTodo(fallar: string[] = []) {
    const fetchMock = vi.fn(async (url: string) => {
      if (fallar.some((f) => url.endsWith(f))) return json({}, 500)
      if (url.endsWith('/api/versions.json')) return json(['26.23.1'])
      if (url.endsWith('/champion.json')) return json(CHAMPION)
      if (url.endsWith('/item.json')) return json(ITEMS)
      if (url.endsWith('/summoner.json')) return json(HECHIZOS)
      if (url.endsWith('/runesReforged.json')) return json(RUNAS)
      throw new Error(`no simulada: ${url}`)
    })
    vi.stubGlobal('fetch', fetchMock)
    return fetchMock
  }

  beforeEach(() => {
    reiniciarCatalogo()
    reiniciarRecursos()
    localStorage.clear()
  })
  afterEach(() => vi.unstubAllGlobals())

  it('arma las URLs solo con archivos validados y en el host de Data Dragon', async () => {
    const fetchMock = simularTodo()

    const r = await cargarRecursos('es')

    expect(r.items.get(3089)).toEqual({ nombre: 'Sombrero', imagen: `${DATA_DRAGON}/cdn/26.23.1/img/item/3089.png` })
    expect(r.hechizos.get(4)?.imagen).toBe(`${DATA_DRAGON}/cdn/26.23.1/img/spell/SummonerFlash.png`)
    expect(r.runas.get(8112)?.imagen).toBe(`${DATA_DRAGON}/cdn/img/perk-images/Styles/Domination/Electrocute/Electrocute.png`)
    expect(r.runas.get(8100)?.nombre).toBe('Dominación')
    // ../, esquema, ruta absoluta, doble barra, nombre vacío o id no numérico: se ignoran.
    expect([...r.items.keys()]).toEqual([3089])
    expect([...r.hechizos.keys()]).toEqual([4])
    expect(r.runas.has(8300)).toBe(false)
    for (const [url] of fetchMock.mock.calls as unknown as [string][]) expect(url.startsWith(`${DATA_DRAGON}/`)).toBe(true)
    expect(fetchMock.mock.calls.map(([u]) => String(u))).toContain(`${DATA_DRAGON}/cdn/26.23.1/data/es_MX/item.json`)
  })

  it('si falla un archivo se siguen viendo los otros, sin cachear la falla: la próxima carga lo reintenta', async () => {
    simularTodo(['/runesReforged.json'])
    const r = await cargarRecursos('es')
    expect(r.items.size).toBe(1)
    expect(r.runas.size).toBe(0)
    expect(localStorage.getItem('genlol.ddragon.recursos.es')).toBeNull()

    const fetchMock = simularTodo()
    const otra = await cargarRecursos('es')

    expect(fetchMock.mock.calls.some(([u]) => String(u).endsWith('/runesReforged.json'))).toBe(true)
    expect(otra.runas.has(8112)).toBe(true)
    expect(localStorage.getItem('genlol.ddragon.recursos.es')).not.toBeNull()
  })

  it('usa la caché local de la misma versión y la revalida', async () => {
    simularTodo()
    await cargarRecursos('es')
    reiniciarRecursos()
    const guardado = JSON.parse(localStorage.getItem('genlol.ddragon.recursos.es')!)
    guardado.items.push([666, 'Adulterado', 'https://evil.example/x.png'])
    localStorage.setItem('genlol.ddragon.recursos.es', JSON.stringify(guardado))
    const fetchMock = simularTodo()

    const r = await cargarRecursos('es')

    expect(r.items.has(666)).toBe(false)
    expect(r.items.has(3089)).toBe(true)
    expect(fetchMock.mock.calls.some(([u]) => String(u).endsWith('/item.json'))).toBe(false)
  })

  it('extrae la estructura de los árboles solo con runas válidas', async () => {
    simularTodo()
    const r = await cargarRecursos('es')
    expect([...r.arboles.entries()]).toEqual([[8100, [[8112]]]])
  })

  it('una caché vieja sin árboles o con formato inválido se ignora y se vuelve a descargar', async () => {
    for (const cambio of [(g: Record<string, unknown>) => delete g.arboles, (g: Record<string, unknown>) => (g.arboles = [[8100, 'x']])]) {
      localStorage.clear()
      reiniciarRecursos()
      simularTodo()
      await cargarRecursos('es')
      reiniciarRecursos()
      const guardado = JSON.parse(localStorage.getItem('genlol.ddragon.recursos.es')!)
      cambio(guardado)
      localStorage.setItem('genlol.ddragon.recursos.es', JSON.stringify(guardado))
      const fetchMock = simularTodo()
      const r = await cargarRecursos('es')
      expect(fetchMock.mock.calls.some(([u]) => String(u).endsWith('/runesReforged.json'))).toBe(true)
      expect(r.arboles.get(8100)).toEqual([[8112]])
    }
  })

  it('sin localStorage disponible sigue funcionando', async () => {
    simularTodo()
    const setItem = vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('lleno')
    })
    await expect(cargarRecursos('en')).resolves.toMatchObject({ items: expect.any(Map) })
    setItem.mockRestore()
  })
})

describe('habilidades de un campeón (KAN-83)', () => {
  const spell = (name: unknown, full: unknown) => ({ name, image: { full } })
  const WUKONG = {
    data: {
      MonkeyKing: {
        spells: [
          spell('Golpe aplastante', 'MonkeyKingDoubleAttack.png'),
          spell('Guerrero embaucador', 'https://evil.example/x.png'),
          spell('Nimbo', 'MonkeyKingNimbus.png'),
          spell('Ciclón', 'MonkeyKingSpinToWin.png'),
          spell('Quinto', 'sobra.png'),
        ],
      },
    },
  }

  function simularCampeon(respuesta: () => Response = () => json(WUKONG)) {
    const fetchMock = vi.fn(async (url: string) => {
      if (url.endsWith('/api/versions.json')) return json(['26.23.1'])
      if (url.endsWith('/champion.json')) return json(CHAMPION)
      return respuesta()
    })
    vi.stubGlobal('fetch', fetchMock)
    return fetchMock
  }

  beforeEach(() => {
    reiniciarCatalogo()
    reiniciarHabilidades()
    localStorage.clear()
  })
  afterEach(() => vi.unstubAllGlobals())

  it('lee Q, W, E y R de champion/{id}.json y arma las URLs solo con archivos validados', async () => {
    const fetchMock = simularCampeon()
    const habilidades = await cargarHabilidades('es', 62)
    expect(fetchMock.mock.calls.at(-1)?.[0]).toBe(`${DATA_DRAGON}/cdn/26.23.1/data/es_MX/champion/MonkeyKing.json`)
    expect(habilidades).toEqual([
      { nombre: 'Golpe aplastante', imagen: `${DATA_DRAGON}/cdn/26.23.1/img/spell/MonkeyKingDoubleAttack.png` },
      null,
      { nombre: 'Nimbo', imagen: `${DATA_DRAGON}/cdn/26.23.1/img/spell/MonkeyKingNimbus.png` },
      { nombre: 'Ciclón', imagen: `${DATA_DRAGON}/cdn/26.23.1/img/spell/MonkeyKingSpinToWin.png` },
    ])
  })

  it('una habilidad con subcarpeta en la imagen se descarta', async () => {
    simularCampeon(() => json({ data: { MonkeyKing: { spells: [spell('Q', 'carpeta/q.png'), spell('W', 'w.png')] } } }))
    expect(await cargarHabilidades('es', 62)).toEqual([null, { nombre: 'W', imagen: `${DATA_DRAGON}/cdn/26.23.1/img/spell/w.png` }, null, null])
  })

  it('una sola carga por campeón, también con pedidos simultáneos', async () => {
    const fetchMock = simularCampeon()
    await Promise.all([cargarHabilidades('es', 62), cargarHabilidades('es', 62)])
    await cargarHabilidades('es', 62)
    expect(fetchMock.mock.calls.filter(([u]) => String(u).includes('/champion/MonkeyKing.json'))).toHaveLength(1)
  })

  it('un campeón fuera del catálogo falla sin pedir su archivo', async () => {
    const fetchMock = simularCampeon()
    await expect(cargarHabilidades('es', 999)).rejects.toThrow()
    expect(fetchMock.mock.calls.some(([u]) => String(u).includes('/champion/'))).toBe(false)
  })

  it('un 404 o un archivo malformado falla sin cachear la falla', async () => {
    let respuesta = () => json({}, 404)
    const fetchMock = simularCampeon(() => respuesta())
    await expect(cargarHabilidades('es', 62)).rejects.toThrow()
    respuesta = () => json({ data: { MonkeyKing: { spells: 'nada' } } })
    await expect(cargarHabilidades('es', 62)).rejects.toThrow()
    respuesta = () => json(WUKONG)
    await expect(cargarHabilidades('es', 62)).resolves.toHaveLength(4)
    expect(fetchMock.mock.calls.filter(([u]) => String(u).includes('/champion/MonkeyKing.json'))).toHaveLength(3)
  })
})
