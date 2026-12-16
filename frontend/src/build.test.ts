import { describe, expect, it } from 'vitest'
import type { Build } from './api/partidas'
import { claveFragmento, comprasPorMinuto, filasDeArbol, filasDeFragmentos, nivelesDeGrilla, revisarBuild, urlFragmento } from './build'
import { build } from './test-datos'

describe('revisión de la build', () => {
  it('una build completa pasa igual', () => {
    expect(revisarBuild(build())).toEqual(build())
  })

  it('sin build, o sin ningún dato válido, da null', () => {
    const vacia = { estiloPrincipal: null, runasPrincipales: null, runasSecundarias: null, fragmentos: null, compras: null, habilidades: null }
    for (const b of [undefined, null, vacia, { ...vacia, compras: 'x' } as unknown as Build]) expect(revisarBuild(b)).toBeNull()
  })

  it('una lista con un valor inválido, o demasiado larga, se descarta entera; las demás quedan', () => {
    const revisada = revisarBuild({
      ...build(),
      runasPrincipales: [-1, 8139],
      fragmentos: [5008, 5011, 5001, 5002],
      compras: [{ segundo: -5, itemId: 1, venta: false }, { segundo: 10, itemId: 1055, venta: false }],
      habilidades: [1, 9, 2],
    })
    expect(revisada).toEqual({ ...build(), runasPrincipales: null, fragmentos: null, compras: null, habilidades: null })
    expect(revisarBuild(build({ compras: Array(301).fill({ segundo: 1, itemId: 1, venta: false }) }))!.compras).toBeNull()
  })

  it('una lista vacía sigue vacía: no hubo, no es que falte', () => {
    expect(revisarBuild(build({ compras: [], habilidades: [] }))).toMatchObject({ compras: [], habilidades: [] })
  })
})

it('agrupa las compras por minuto, en orden', () => {
  const e = (segundo: number, itemId: number) => ({ segundo, itemId, venta: false })
  expect(comprasPorMinuto([e(125, 3), e(5, 1), e(59, 2), e(179, 4)])).toEqual([
    { minuto: 0, eventos: [e(5, 1), e(59, 2)] },
    { minuto: 2, eventos: [e(125, 3), e(179, 4)] },
  ])
})

it('la grilla tiene 18 niveles, o más si el jugador los pasó', () => {
  expect(nivelesDeGrilla([1, 2])).toHaveLength(18)
  expect(nivelesDeGrilla(Array(20).fill(1))).toHaveLength(20)
})

it('un fragmento fuera de la lista cerrada se ve como desconocido', () => {
  expect(claveFragmento(5008)).toBe('build.fragmento.fuerzaAdaptable')
  expect(claveFragmento(9999)).toBe('build.fragmento.desconocido')
})

describe('fragmentos y árbol de runas (KAN-82)', () => {
  it('tres filas con la opción elegida de cada una', () => {
    const filas = filasDeFragmentos([5008, 5010, 5011])
    expect(filas.map((f) => f.map((o) => o.id))).toEqual([[5008, 5005, 5007], [5008, 5010, 5001], [5011, 5013, 5001]])
    expect(filas.map((f) => f.filter((o) => o.elegida).map((o) => o.id))).toEqual([[5008], [5010], [5011]])
  })

  it('un fragmento viejo o desconocido se agrega a su fila como elegido', () => {
    const filas = filasDeFragmentos([5008, 5002, 9999])
    expect(filas[1].at(-1)).toEqual({ id: 5002, elegida: true })
    expect(filas[2].at(-1)).toEqual({ id: 9999, elegida: true })
    expect(filasDeFragmentos([]).flat().some((o) => o.elegida)).toBe(false)
  })

  it('el ícono del fragmento sale de una lista cerrada en Data Dragon', () => {
    expect(urlFragmento(5008)).toBe('https://ddragon.leagueoflegends.com/cdn/img/perk-images/StatMods/StatModsAdaptiveForceIcon.png')
    expect(urlFragmento(9999)).toBeNull()
  })

  const arboles = new Map([[8100, [[1, 2], [3, 4], [5, 6], [7, 8]]]])

  it('la rama principal lleva todos los slots y la secundaria, sin el de piedras clave', () => {
    expect(filasDeArbol(arboles, 8100, [1, 3, 5, 7], false)).toHaveLength(4)
    const sec = filasDeArbol(arboles, 8100, [3, 5], true)!
    expect(sec.map((f) => f.map((o) => o.id))).toEqual([[3, 4], [5, 6], [7, 8]])
    expect(sec.flat().filter((o) => o.elegida).map((o) => o.id)).toEqual([3, 5])
  })

  it('sin árbol, sin estilo o con una runa que no está en él da null', () => {
    expect(filasDeArbol(undefined, 8100, [1], false)).toBeNull()
    expect(filasDeArbol(arboles, 8999, [1], false)).toBeNull()
    expect(filasDeArbol(arboles, null, [], false)).toBeNull()
    expect(filasDeArbol(arboles, 8100, [1, 99], false)).toBeNull()
    expect(filasDeArbol(arboles, 8100, [1], true)).toBeNull()
  })
})
