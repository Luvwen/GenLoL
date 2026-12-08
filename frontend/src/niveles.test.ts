/// <reference types="node" />
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { claseNivel, decoracionPartida, nivelDeKda, nivelDeNota, nivelDePuesto, nivelDeWinrate } from './niveles'

describe('nivel del % de victorias', () => {
  it.each([
    [0, 1],
    [37.99, 1],
    [38, 2],
    [43.99, 2],
    [44, 3],
    [48, 4],
    [52, 5],
    [58, 6],
    [63, 6],
    [65, 7],
    [69.99, 7],
    [70, 8],
    [100, 8],
  ] as const)('%s %% → %s', (winrate, nivel) => {
    expect(nivelDeWinrate(winrate)).toBe(nivel)
  })
})

describe('nivel del KDA', () => {
  it.each([
    [0, 1],
    [1.49, 1],
    [1.5, 2],
    [2, 3],
    [2.5, 4],
    [3, 5],
    [3.5, 6],
    [4.5, 7],
    [5.99, 7],
    [6, 8],
    // Sin muertes: KDA perfecto.
    [Infinity, 8],
  ] as const)('%s → %s', (kda, nivel) => {
    expect(nivelDeKda(kda)).toBe(nivel)
  })
})

describe('nivel de la Nota', () => {
  it.each([
    [0, 1],
    [2.99, 1],
    [3, 2],
    [4, 3],
    [5, 4],
    [6, 5],
    [7, 6],
    [8, 7],
    [8.99, 7],
    [9, 8],
    [10, 8],
  ] as const)('%s → %s', (nota, nivel) => {
    expect(nivelDeNota(nota)).toBe(nivel)
  })
})

describe('nivel del Puesto promedio (menor es mejor)', () => {
  it.each([
    [10, 1],
    [7.51, 1],
    [7.5, 2],
    [6.51, 2],
    [6.5, 3],
    [6, 4],
    [5.01, 4],
    [5, 5],
    [4.5, 6],
    [3.5, 7],
    [2.51, 7],
    [2.5, 8],
    [1, 8],
  ] as const)('%s → %s', (puesto, nivel) => {
    expect(nivelDePuesto(puesto)).toBe(nivel)
  })
})

describe('valores inválidos y clase', () => {
  it.each([null, undefined, NaN])('%s no da nivel ni lanza', (valor) => {
    for (const funcion of [nivelDeWinrate, nivelDeKda, nivelDeNota, nivelDePuesto]) {
      expect(funcion(valor)).toBeNull()
    }
    expect(claseNivel(nivelDeWinrate(valor))).toBe('')
  })

  it('una sola Partida colorea igual (sin muestra mínima)', () => {
    expect(nivelDeWinrate(100)).toBe(8)
    expect(nivelDeWinrate(0)).toBe(1)
  })

  it('la clase sale de una lista cerrada', () => {
    expect([1, 2, 3, 4, 5, 6, 7, 8].map((n) => claseNivel(n as 1))).toEqual([
      'nivel-1',
      'nivel-2',
      'nivel-3',
      'nivel-4',
      'nivel-5',
      'nivel-6',
      'nivel-7',
      'nivel-8',
    ])
  })
})

// --- Tokens y estilos en index.css ---

const css = readFileSync(resolve(__dirname, 'index.css'), 'utf-8')

function token(nombre: string): string {
  const valor = new RegExp(`--${nombre}:\\s*([^;]+);`).exec(css)?.[1].trim()
  if (!valor) throw new Error(`falta --${nombre}`)
  const referencia = /^var\(--([\w-]+)\)$/.exec(valor)
  return referencia ? token(referencia[1]) : valor
}

type Rgb = [number, number, number]
const rgb = (hex: string): Rgb => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16)) as Rgb
const luminancia = (c: Rgb) => {
  const [r, g, b] = c.map((v) => {
    const s = v / 255
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}
const contraste = (a: Rgb, b: Rgb) => {
  const [x, y] = [luminancia(a), luminancia(b)].sort((m, n) => n - m)
  return (x + 0.05) / (y + 0.05)
}
function tono([r, g, b]: Rgb) {
  const [rr, gg, bb] = [r / 255, g / 255, b / 255]
  const max = Math.max(rr, gg, bb)
  const d = max - Math.min(rr, gg, bb)
  const h = max === rr ? ((gg - bb) / d) % 6 : max === gg ? (bb - rr) / d + 2 : (rr - gg) / d + 4
  return (h * 60 + 360) % 360
}

const NIVELES = [1, 2, 3, 4, 5, 6, 7, 8].map((n) => token(`nivel-${n}`))
// Colores base de la tarjeta; el 4 es el neutro.
const BASE = ['#b51a00', '#e32400', '#ff4013', null, '#669c35', '#1866e7', '#0056d6', '#ffd700']

describe('tokens --nivel-1..8', () => {
  it('existen, son 8 distintos y el 4 es --texto-suave', () => {
    expect(NIVELES.every((c) => /^#[0-9a-f]{6}$/i.test(c))).toBe(true)
    expect(new Set(NIVELES.map((c) => c.toLowerCase())).size).toBe(8)
    expect(css).toMatch(/--nivel-4:\s*var\(--texto-suave\);/)
    expect(token('nivel-4').toLowerCase()).toBe('#9ba7b9')
  })

  it('cada .nivel-N usa su token y existen las clases de excelencia', () => {
    for (let n = 1; n <= 8; n++) expect(css).toMatch(new RegExp(`\\.nivel-${n} \\{\\s*color: var\\(--nivel-${n}\\);`))
    expect(css).toMatch(/\.glow-dorado \{/)
    expect(css).toMatch(/\.borde-excelencia \{[^}]*animation:/)
  })

  it('ya no quedan los tramos viejos', () => {
    expect(css).not.toMatch(/\.tramo--|calificacion__nota--/)
  })
})

describe('accesibilidad de la escala', () => {
  it.each(NIVELES.map((c, i) => [i + 1, c]))('nivel %s (%s) tiene contraste ≥ 4,5:1 sobre --superficie y --superficie-alta', (_, color) => {
    expect(contraste(rgb(color), rgb(token('superficie')))).toBeGreaterThanOrEqual(4.5)
    expect(contraste(rgb(color), rgb(token('superficie-alta')))).toBeGreaterThanOrEqual(4.5)
  })

  it('el aclarado conserva el tono de cada color base (±3°)', () => {
    BASE.forEach((base, i) => {
      if (base === null) return
      const diferencia = Math.abs(tono(rgb(base)) - tono(rgb(NIVELES[i])))
      expect(Math.min(diferencia, 360 - diferencia), `nivel ${i + 1}`).toBeLessThanOrEqual(3)
    })
  })

  it('con prefers-reduced-motion el borde de excelencia no se anima', () => {
    const bloques = css.split('@media (prefers-reduced-motion: reduce)').slice(1)
    expect(bloques.some((b) => /^\s*\{\s*\.borde-excelencia \{\s*animation: none;/.test(b))).toBe(true)
  })
})

describe('decoracionPartida (KAN-59)', () => {
  it.each([
    [8, false, null],
    // Se compara lo que se ve (1 decimal): 8,04 → "8,0"; 8,06 → "8,1"; 9,44 → "9,4"; 9,46 → "9,5".
    [8.04, false, null],
    [8.06, false, 'glow'],
    [8.1, false, 'glow'],
    [9.44, false, 'glow'],
    [9.46, false, 'excelencia'],
    [9.5, false, 'excelencia'],
    [10, false, 'excelencia'],
    [9.8, true, null],
    [8.6, true, null],
    [null, false, null],
    [Number.NaN, false, null],
  ] as const)('Nota %s, abandono %s → %s', (nota, abandono, esperado) => {
    expect(decoracionPartida(nota, abandono)).toBe(esperado)
  })
})
