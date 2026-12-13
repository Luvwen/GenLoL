import type { Build, EventoItem } from './api/partidas'
import type { Clave } from './i18n/es'

/*
 * Lógica pura de la pestaña Build (KAN-70). Lo que llega de la API se revisa antes de mostrarse: una
 * lista con un dato fuera de rango se descarta entera, sin romper la pantalla.
 */

/** Mismos topes que la base (KAN-69). */
const MAX_COMPRAS = 300
const MAX_NIVEL = 30
/** Columnas mínimas de la grilla, para que no cambie de ancho entre jugadores de una Partida normal. */
const NIVELES_BASE = 18

export const HABILIDADES = ['Q', 'W', 'E', 'R'] as const

/** Fragmentos de runas: no vienen en Data Dragon. Lista cerrada; un id nuevo se ve como "Fragmento {id}". */
const FRAGMENTOS: ReadonlyMap<number, Clave> = new Map([
  [5001, 'build.fragmento.vidaNivel'],
  [5002, 'build.fragmento.armadura'],
  [5003, 'build.fragmento.resistenciaMagica'],
  [5005, 'build.fragmento.velocidadAtaque'],
  [5007, 'build.fragmento.velocidadHabilidades'],
  [5008, 'build.fragmento.fuerzaAdaptable'],
  [5010, 'build.fragmento.velocidadMovimiento'],
  [5011, 'build.fragmento.vida'],
  [5013, 'build.fragmento.tenacidad'],
])

export const claveFragmento = (id: number): Clave => FRAGMENTOS.get(id) ?? 'build.fragmento.desconocido'

const esEntero = (v: unknown, minimo: number, maximo: number): v is number =>
  typeof v === 'number' && Number.isInteger(v) && v >= minimo && v <= maximo
const esId = (v: unknown): v is number => esEntero(v, 1, 999_999)
const esEvento = (v: unknown): v is EventoItem => {
  const e = v as Partial<EventoItem> | null
  return !!e && esId(e.itemId) && esEntero(e.segundo, 0, 86_400)
}

/** La lista entera o null: con un hueco, el orden que se muestra sería falso. */
const listaDe = <T>(v: unknown, maximo: number, valido: (x: unknown) => x is T): T[] | null =>
  Array.isArray(v) && v.length <= maximo && v.every(valido) ? v : null

/** La build con solo datos válidos; null si no vino o no queda nada que mostrar. Cada lista null es "sin dato"; vacía, "no hubo". */
export function revisarBuild(build: Build | null | undefined): Build | null {
  if (!build || typeof build !== 'object') return null
  const revisada: Build = {
    estiloPrincipal: esId(build.estiloPrincipal) ? build.estiloPrincipal : null,
    runasPrincipales: listaDe(build.runasPrincipales, 4, esId),
    runasSecundarias: listaDe(build.runasSecundarias, 2, esId),
    fragmentos: listaDe(build.fragmentos, 3, esId),
    compras: listaDe(build.compras, MAX_COMPRAS, esEvento),
    habilidades: listaDe(build.habilidades, MAX_NIVEL, (h): h is number => esEntero(h, 1, 4)),
  }
  return Object.values(revisada).every((v) => v === null) ? null : revisada
}

export type Minuto = { minuto: number; eventos: EventoItem[] }

/** Compras y ventas agrupadas por minuto de juego, en orden. */
export function comprasPorMinuto(compras: readonly EventoItem[]): Minuto[] {
  const minutos: Minuto[] = []
  for (const evento of compras.toSorted((a, b) => a.segundo - b.segundo)) {
    const minuto = Math.floor(evento.segundo / 60)
    const ultimo = minutos.at(-1)
    if (ultimo?.minuto === minuto) ultimo.eventos.push(evento)
    else minutos.push({ minuto, eventos: [evento] })
  }
  return minutos
}

/** Niveles que muestra la grilla: los habituales, o más si el jugador los pasó. */
export const nivelesDeGrilla = (habilidades: readonly number[]): number[] =>
  Array.from({ length: Math.max(NIVELES_BASE, habilidades.length) }, (_, i) => i + 1)
