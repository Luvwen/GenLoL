import { DATA_DRAGON, type Recursos } from './api/dataDragon'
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

/** Archivos de los íconos de fragmentos (KAN-82): constantes del código, nunca algo que venga del servidor. */
const ARCHIVOS_FRAGMENTO: ReadonlyMap<number, string> = new Map([
  [5008, 'StatModsAdaptiveForceIcon.png'],
  [5005, 'StatModsAttackSpeedIcon.png'],
  [5007, 'StatModsCDRScalingIcon.png'],
  [5010, 'StatModsMovementSpeedIcon.png'],
  [5001, 'StatModsHealthScalingIcon.png'],
  [5011, 'StatModsHealthPlusIcon.png'],
  [5013, 'StatModsTenacityIcon.png'],
  [5002, 'StatModsArmorIcon.png'],
  [5003, 'StatModsMagicResIcon.MagicResist_Fix.png'],
])

/** Ícono del fragmento en Data Dragon; null si el id no es uno conocido (se ve el marcador con texto). */
export function urlFragmento(id: number): string | null {
  const archivo = ARCHIVOS_FRAGMENTO.get(id)
  return archivo ? `${DATA_DRAGON}/cdn/img/perk-images/StatMods/${archivo}` : null
}

/** Opciones de cada fila de fragmentos en el parche actual: ofensiva, flexible y defensiva. */
const FILAS_FRAGMENTOS: readonly (readonly number[])[] = [
  [5008, 5005, 5007],
  [5008, 5010, 5001],
  [5011, 5013, 5001],
]

export type Opcion = { id: number; elegida: boolean }

/**
 * Las tres filas de fragmentos con la opción elegida de cada una. El fragmento i es el de la fila i; si
 * no es una de las opciones actuales (parche viejo o id desconocido) se agrega a su fila como elegido.
 */
export function filasDeFragmentos(fragmentos: readonly number[]): Opcion[][] {
  return FILAS_FRAGMENTOS.map((opciones, i) => {
    const elegido = fragmentos[i]
    const fila = opciones.map((id) => ({ id, elegida: id === elegido }))
    return elegido === undefined || opciones.includes(elegido) ? fila : [...fila, { id: elegido, elegida: true }]
  })
}

/**
 * Filas de un árbol de runas con las elegidas marcadas. La rama principal muestra todos los slots (el
 * primero es el de piedras clave); la secundaria, sin ese. null si no hay árbol para el estilo o alguna
 * elegida no está en él: el llamador muestra entonces la lista plana de lo elegido.
 */
export function filasDeArbol(
  arboles: Recursos['arboles'] | undefined,
  estilo: number | null,
  elegidas: readonly number[],
  secundaria: boolean,
): Opcion[][] | null {
  const slots = estilo === null ? undefined : arboles?.get(estilo)
  if (!slots?.length) return null
  const filas = (secundaria ? slots.slice(1) : slots).map((fila) => fila.map((id) => ({ id, elegida: elegidas.includes(id) })))
  const mostradas = new Set(filas.flat().map((o) => o.id))
  if (filas.length === 0 || !elegidas.every((id) => mostradas.has(id))) return null
  return filas
}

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
export const nivelesDeGrilla = (habilidades: readonly (number | null)[]): number[] =>
  Array.from({ length: Math.max(NIVELES_BASE, habilidades.length) }, (_, i) => i + 1)
