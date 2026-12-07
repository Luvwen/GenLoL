import { describe, expect, it } from 'vitest'
import { filtrosDeUrl, nivelNota, parametrosDeFiltros, resumir, tramoWinrate, unir } from './historial'
import { partida } from './test-datos'

describe('resumen de las Partidas cargadas', () => {
  it('cuenta V/D sin los Remakes y promedia solo las que tienen Nota o Puesto', () => {
    const r = resumir([
      partida({ id: '1', gano: true, nota: 8, puesto: 1 }),
      partida({ id: '2', gano: false, nota: 6, puesto: 5 }),
      partida({ id: '3', gano: true, nota: null, puesto: null, estado: 'COLA_NO_EVALUABLE' }),
      partida({ id: '4', gano: false, nota: null, puesto: null, estado: 'REMAKE' }),
      partida({ id: '5', gano: false, nota: null, puesto: 10, estado: 'ABANDONO' }),
    ])
    expect(r).toEqual({ victorias: 2, derrotas: 2, winrate: 50, notaPromedio: 7, puestoPromedio: 16 / 3 })
  })

  it('sin Partidas (o solo Remakes) no inventa ceros', () => {
    expect(resumir([])).toEqual({ victorias: 0, derrotas: 0, winrate: null, notaPromedio: null, puestoPromedio: null })
    expect(resumir([partida({ estado: 'REMAKE', nota: null, puesto: null })]).winrate).toBeNull()
  })
})

describe('tramo de color por % de victorias', () => {
  it.each([
    [0, 'carmesi'],
    [19, 'carmesi'],
    [19.4, 'carmesi'],
    [19.5, 'rojo-intenso'],
    [20, 'rojo-intenso'],
    [29, 'rojo-intenso'],
    [30, 'rojo'],
    [40, 'rojo-leve'],
    [49, 'rojo-leve'],
    [50, 'celeste'],
    [59, 'celeste'],
    [60, 'azul-dorado'],
    [69, 'azul-dorado'],
    [70, 'dorado'],
    [100, 'dorado'],
  ] as const)('%s %% → %s', (winrate, tramo) => {
    expect(tramoWinrate(winrate)).toBe(tramo)
  })
})

describe('color de la Nota', () => {
  it.each([
    [0, 'baja'],
    [4.99, 'baja'],
    [5, 'media'],
    [6.99, 'media'],
    [7, 'alta'],
    [8.49, 'alta'],
    [8.5, 'excelente'],
    [10, 'excelente'],
  ] as const)('%s → %s', (nota, nivel) => {
    expect(nivelNota(nota)).toBe(nivel)
  })
})

describe('filtros en la URL', () => {
  it('toma solo valores de las listas cerradas', () => {
    expect(filtrosDeUrl(new URLSearchParams('cola=440&campeon=103&rol=UTILITY'))).toEqual({ cola: 440, campeon: 103, rol: 'UTILITY' })
    expect(filtrosDeUrl(new URLSearchParams('cola=490&campeon=0103&rol=utility'))).toEqual({})
    expect(filtrosDeUrl(new URLSearchParams('cola=4400&campeon=1e3&rol=../x'))).toEqual({})
    expect(filtrosDeUrl(new URLSearchParams('cola=%20420&campeon=-1'))).toEqual({})
  })

  it('vuelve a la URL sin los vacíos', () => {
    expect(parametrosDeFiltros({ cola: 450, rol: 'TOP' })).toEqual({ cola: '450', rol: 'TOP' })
    expect(parametrosDeFiltros({})).toEqual({})
  })
})

describe('unir páginas', () => {
  it('no repite Partidas y conserva el orden', () => {
    const a = [partida({ id: '1' }), partida({ id: '2' })]
    const b = [partida({ id: '2' }), partida({ id: '3' })]
    expect(unir(a, b).map((p) => p.id)).toEqual(['1', '2', '3'])
  })
})
