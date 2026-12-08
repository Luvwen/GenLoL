import { describe, expect, it } from 'vitest'
import { anchoDano, equiposDe } from './detalle'
import { detalle, participante } from './test-datos'

describe('equipos del detalle', () => {
  it('usa los equipos de la API, en orden', () => {
    const rojo = { equipo: 200, gano: false, asesinatos: 12, torres: 3, inhibidores: 0, dragones: 1, heraldos: 0, barones: 0 }
    const azul = { equipo: 100, gano: true, asesinatos: 30, torres: 9, inhibidores: 2, dragones: 3, heraldos: 1, barones: 1 }
    expect(equiposDe(detalle({ equipos: [rojo, azul] }))).toEqual([azul, rojo])
  })

  it('ordenar los equipos no muta la respuesta de la API (KAN-65)', () => {
    const rojo = { equipo: 200, gano: false, asesinatos: 12, torres: 3, inhibidores: 0, dragones: 1, heraldos: 0, barones: 0 }
    const azul = { equipo: 100, gano: true, asesinatos: 30, torres: 9, inhibidores: 2, dragones: 3, heraldos: 1, barones: 1 }
    const equipos = Object.freeze([rojo, azul])
    const partida = detalle({ equipos: equipos as typeof rojo[] })

    expect(equiposDe(partida)).toEqual([azul, rojo])
    expect(partida.equipos).toEqual([rojo, azul])
  })

  it('una respuesta vieja, sin equipos: resultado y kills salen de los Participantes y los objetivos quedan en null', () => {
    const e = equiposDe(detalle())
    expect(e.map((x) => [x.equipo, x.gano, x.asesinatos])).toEqual([
      [100, true, 9 + 8 + 7 + 6 + 5],
      [200, false, 4 + 3 + 2 + 1 + 10],
    ])
    expect(e[0]).toMatchObject({ torres: null, inhibidores: null, dragones: null, heraldos: null, barones: null })
    expect(equiposDe(detalle({ participantes: [] }))).toEqual([])
    expect(equiposDe(detalle({ equipos: [], participantes: [participante(1)] }))).toHaveLength(1)
  })
})

describe('ancho de la barra de daño', () => {
  it('es proporcional al mayor daño de la Partida', () => {
    expect(anchoDano(10_000, 20_000)).toBe(50)
    expect(anchoDano(20_000, 20_000)).toBe(100)
  })

  it('daño 0, máximo 0 o valores no finitos dan 0; nunca pasa de 100', () => {
    expect(anchoDano(0, 20_000)).toBe(0)
    expect(anchoDano(0, 0)).toBe(0)
    expect(anchoDano(500, 0)).toBe(0)
    expect(anchoDano(Number.NaN, 100)).toBe(0)
    expect(anchoDano(100, Number.NaN)).toBe(0)
    expect(anchoDano(Number.POSITIVE_INFINITY, 100)).toBe(0)
    expect(anchoDano(-50, 100)).toBe(0)
    expect(anchoDano(300, 100)).toBe(100)
  })
})
