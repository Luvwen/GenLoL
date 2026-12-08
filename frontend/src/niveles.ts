/*
 * Escala única de 8 niveles de color (KAN-55) para % de victorias, KDA, Nota y Puesto promedio.
 * 1 es el peor y 8 el mejor; el 4 es neutro. Cada rango incluye su límite inferior y se colorea
 * siempre, sin muestra mínima. Los colores viven en index.css (--nivel-1..8 y .nivel-1..8): aquí
 * solo se decide el nivel y la clase, de una lista cerrada, nunca un color (CSP style-src 'self').
 */

export type Nivel = 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8

/** Límites inferiores de los niveles 2 a 8, de menor a mayor. */
type Limites = readonly [number, number, number, number, number, number, number]

const LIMITES_WINRATE: Limites = [38, 44, 48, 52, 58, 65, 70]
const LIMITES_KDA: Limites = [1.5, 2, 2.5, 3, 3.5, 4.5, 6]
const LIMITES_NOTA: Limites = [3, 4, 5, 6, 7, 8, 9]
/** En el Puesto menor es mejor: límites superiores de los niveles 2 a 8, de mayor a menor. */
const LIMITES_PUESTO: Limites = [7.5, 6.5, 6, 5, 4.5, 3.5, 2.5]

const esValido = (valor: number | null | undefined): valor is number => typeof valor === 'number' && !Number.isNaN(valor)

function nivelCreciente(valor: number | null | undefined, limites: Limites): Nivel | null {
  if (!esValido(valor)) return null
  return (1 + limites.filter((limite) => valor >= limite).length) as Nivel
}

/** % de victorias, de 0 a 100 y sin redondear. */
export const nivelDeWinrate = (winrate: number | null | undefined) => nivelCreciente(winrate, LIMITES_WINRATE)

/** KDA; sin muertes llega como Infinity y cae en el nivel 8. */
export const nivelDeKda = (kda: number | null | undefined) => nivelCreciente(kda, LIMITES_KDA)

/** Nota de 0 a 10. */
export const nivelDeNota = (nota: number | null | undefined) => nivelCreciente(nota, LIMITES_NOTA)

/** Puesto promedio del 1 al 10. El rango 6,5–7,5 incluye el 7,5; ≤ 2,5 es el nivel 8. */
export function nivelDePuesto(puesto: number | null | undefined): Nivel | null {
  if (!esValido(puesto)) return null
  return (1 + LIMITES_PUESTO.filter((limite) => puesto <= limite).length) as Nivel
}

const CLASES = ['nivel-1', 'nivel-2', 'nivel-3', 'nivel-4', 'nivel-5', 'nivel-6', 'nivel-7', 'nivel-8'] as const

/** Clase de color del nivel; sin nivel (valor inválido) no hay clase y el texto queda con su color. */
export function claseNivel(nivel: Nivel | null): (typeof CLASES)[number] | '' {
  return nivel === null ? '' : CLASES[nivel - 1]
}

/** Nota desde la que la fila del historial lleva glow dorado (estrictamente mayor, KAN-59). */
export const NOTA_GLOW = 8
/** Nota desde la que lleva el borde multicolor de excelencia (inclusive, KAN-59). */
export const NOTA_EXCELENCIA = 9.5

export type Decoracion = 'glow' | 'excelencia' | null

/**
 * Decoración de una fila del historial según su Nota (KAN-59): más de 8 → glow dorado; 9,5 o más →
 * borde de excelencia. Se compara la Nota redondeada a 1 decimal, la que se ve: un 8,04 se muestra
 * "8,0" y no lleva glow; un 9,46 se muestra "9,5" y lleva el borde. Un Abandono nunca se decora,
 * aunque traiga una Nota; sin Nota, tampoco.
 */
export function decoracionPartida(nota: number | null | undefined, abandono: boolean): Decoracion {
  if (abandono || nota == null || Number.isNaN(nota)) return null
  const visible = Math.round(nota * 10) / 10
  if (visible >= NOTA_EXCELENCIA) return 'excelencia'
  return visible > NOTA_GLOW ? 'glow' : null
}
