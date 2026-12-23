import { HABILIDADES } from '../build'
import type { CodigoRegion } from '../regiones'
import { ROLES } from '../roles'
import type { TIERS_RIOT } from '../componentes/InsigniaRango'
import { apiGet, ApiError, RESPUESTA_INVALIDA } from './cliente'

/*
 * Estadísticas de un campeón (KAN-110). El cuerpo se revisa campo por campo: un bloque mal formado o
 * ausente queda como no disponible (null) sin romper el resto; un cuerpo irreconocible es un error.
 */

export type Tier = (typeof TIERS_RIOT)[number]

export type FiltrosCampeon = { rol?: string; tier?: Tier; region?: CodigoRegion }

/**
 * Un bloque con la opción más usada: `partidas` y `victorias` son las de esa opción, sobre
 * `partidasConDato`. Sin partidas, `winrate` y `contenido` son null.
 */
export type Bloque<C> = {
  partidas: number
  victorias: number
  winrate: number | null
  partidasConDato: number
  contenido: C | null
}

export type Runas = {
  estiloPrincipal: number
  principales: number[]
  estiloSecundario: number
  secundarias: number[]
  fragmentos: number[]
}
export type Hechizos = { hechizo1: number; hechizo2: number }
/** `prioridad` y `niveles` usan 1=Q, 2=W, 3=E y 4=R. */
export type Habilidades = { prioridad: number[]; niveles: (number | null)[] }
export type ItemsElegidos = { items: number[] }
/** Los cores más jugados, de 0 a 3, cada uno sobre el total de partidas con core. */
export type Cores = { partidasConDato: number; opciones: Bloque<ItemsElegidos>[] }
/** Orden de compra más jugado de los componentes de un ítem (KAN-118); vacío = se compra de una vez. */
export type Camino = { partidas: number; partidasConDato: number; componentes: number[] }
export type OpcionItem = { item: number; partidas: number; victorias: number; winrate: number }
export type Posicion = 4 | 5 | 6
/** Las opciones para el 4.º, 5.º o 6.º objeto; `datos` null es no disponible. */
export type OpcionesPosicion = { posicion: Posicion; datos: { partidasConDato: number; items: OpcionItem[] } | null }

/** Sobre `base` partidas (o participaciones, con filtro de rango); `valor` es null solo sin base. */
export type PickRate = { valor: number | null; base: number }
export type SinBanRate = 'SIN_DATOS' | 'FILTRO_DE_RANGO'
export type BanRate = { valor: number; baneos: number; conDato: number } | { motivo: SinBanRate }

export const LETRAS = ['S', 'A', 'B', 'C', 'D'] as const
export type Letra = (typeof LETRAS)[number]
export type SinCategoria = 'MUESTRA_INSUFICIENTE' | 'POCOS_COMPARABLES' | 'NO_DISPONIBLE'
/** La letra frente a los demás campeones de la posición, o por qué no hay (KAN-116). */
export type Categoria = { letra: Letra; puntaje: number; comparados: number; usaBanRate: boolean } | { motivo: SinCategoria }

export type EstadisticasCampeon = {
  rol: string | null
  partidas: number
  victorias: number
  winrate: number | null
  partidasMuestra: number
  /** null: no disponible. */
  pickRate: PickRate | null
  /** null: no disponible. */
  banRate: BanRate | null
  categoria: Categoria
  runas: Bloque<Runas> | null
  hechizos: Bloque<Hechizos> | null
  habilidades: Bloque<Habilidades> | null
  iniciales: Bloque<ItemsElegidos> | null
  cores: Cores | null
  /** Por id de ítem; sin entrada, no disponible. */
  caminos: ReadonlyMap<number, Camino>
  /** null: no disponible. */
  opciones: OpcionesPosicion[] | null
}

const POSICIONES: readonly Posicion[] = [4, 5, 6]
const NIVELES = 18
const MAX_INICIALES = 12
const MAX_OPCIONES = 3
const MAX_CORES = 3

type Objeto = Record<string, unknown>

const esObjeto = (v: unknown): v is Objeto => typeof v === 'object' && v !== null && !Array.isArray(v)
const esEntero = (v: unknown, minimo: number, maximo: number): v is number =>
  typeof v === 'number' && Number.isInteger(v) && v >= minimo && v <= maximo
const esCantidad = (v: unknown): v is number => esEntero(v, 0, Number.MAX_SAFE_INTEGER)
/** Tres ítems de tres cores, y el tope de componentes de la API. */
const MAX_CAMINOS = 9
const MAX_COMPONENTES = 64

const esId = (v: unknown): v is number => esEntero(v, 1, 999_999)
const esWinrate = (v: unknown): v is number => typeof v === 'number' && v >= 0 && v <= 100

/** Lista de ids con un largo exacto; null si no. */
const ids = (v: unknown, largo: number): number[] | null => (Array.isArray(v) && v.length === largo && v.every(esId) ? v : null)

/** Cuántas partidas y victorias, y su winrate (null solo sin partidas); null si no cuadran. */
function recuento(v: Objeto): { partidas: number; victorias: number; winrate: number | null } | null {
  const { partidas, victorias, winrate } = v
  if (!esCantidad(partidas) || !esEntero(victorias, 0, partidas)) return null
  if (partidas === 0) return { partidas, victorias, winrate: null }
  return esWinrate(winrate) ? { partidas, victorias, winrate } : null
}

function bloque<C>(v: unknown, contenido: (v: Objeto) => C | null): Bloque<C> | null {
  if (!esObjeto(v)) return null
  const cuenta = recuento(v)
  const { partidasConDato } = v
  if (!cuenta || !esCantidad(partidasConDato) || cuenta.partidas > partidasConDato) return null
  if (cuenta.partidas === 0) return { ...cuenta, partidasConDato, contenido: null }
  const leido = contenido(v)
  return leido ? { ...cuenta, partidasConDato, contenido: leido } : null
}

function runas(v: Objeto): Runas | null {
  const principales = ids(v.principales, 4)
  const secundarias = ids(v.secundarias, 2)
  const fragmentos = ids(v.fragmentos, 3)
  if (!principales || !secundarias || !fragmentos || !esId(v.estiloPrincipal) || !esId(v.estiloSecundario)) return null
  return { estiloPrincipal: v.estiloPrincipal, principales, estiloSecundario: v.estiloSecundario, secundarias, fragmentos }
}

const hechizos = (v: Objeto): Hechizos | null =>
  esId(v.hechizo1) && esId(v.hechizo2) ? { hechizo1: v.hechizo1, hechizo2: v.hechizo2 } : null

function habilidades(v: Objeto): Habilidades | null {
  const { prioridad, niveles } = v
  // Q, W y E, cada una una vez: la R no se prioriza.
  const basicas = HABILIDADES.length - 1
  if (!Array.isArray(prioridad) || prioridad.length !== basicas || new Set(prioridad).size !== basicas) return null
  if (!prioridad.every((h) => esEntero(h, 1, basicas))) return null
  if (!Array.isArray(niveles) || niveles.length !== NIVELES || !niveles.every((h) => h === null || esEntero(h, 1, 4))) return null
  return { prioridad, niveles }
}

const iniciales = (v: Objeto): ItemsElegidos | null => {
  const { items } = v
  return Array.isArray(items) && items.length > 0 && items.length <= MAX_INICIALES && items.every(esId) ? { items } : null
}

const core = (v: Objeto): ItemsElegidos | null => {
  const items = ids(v.items, 3)
  return items ? { items } : null
}

function cores(v: unknown): Cores | null {
  if (!esObjeto(v) || !Array.isArray(v.opciones) || v.opciones.length > MAX_CORES) return null
  const { partidasConDato } = v
  // Hay cores si y solo si hay partidas con core.
  if (!esCantidad(partidasConDato) || (partidasConDato === 0) !== (v.opciones.length === 0)) return null
  const opciones = v.opciones.map((o) => (esObjeto(o) ? bloque({ ...o, partidasConDato }, core) : null))
  return opciones.every((o): o is Bloque<ItemsElegidos> => o !== null && o.contenido !== null) ? { partidasConDato, opciones } : null
}

function caminos(v: unknown): Map<number, Camino> {
  const porItem = new Map<number, Camino>()
  if (!Array.isArray(v)) return porItem
  for (const c of v.slice(0, MAX_CAMINOS)) {
    if (!esObjeto(c) || !esId(c.item) || !esEntero(c.partidasConDato, 1, Number.MAX_SAFE_INTEGER)) continue
    const { item, partidas, partidasConDato, componentes } = c
    if (!esEntero(partidas, 1, partidasConDato) || !Array.isArray(componentes)) continue
    if (componentes.length <= MAX_COMPONENTES && componentes.every(esId)) porItem.set(item, { partidas, partidasConDato, componentes })
  }
  return porItem
}

function opcionItem(v: unknown): OpcionItem | null {
  if (!esObjeto(v) || !esId(v.item)) return null
  const cuenta = recuento(v)
  return cuenta && cuenta.winrate !== null ? { item: v.item, partidas: cuenta.partidas, victorias: cuenta.victorias, winrate: cuenta.winrate } : null
}

function datosPosicion(v: Objeto | undefined): OpcionesPosicion['datos'] {
  if (!v || !esCantidad(v.partidasConDato) || !Array.isArray(v.items) || v.items.length > MAX_OPCIONES) return null
  const items = v.items.map(opcionItem)
  const total = v.partidasConDato
  return items.every((i): i is OpcionItem => i !== null && i.partidas <= total) ? { partidasConDato: total, items } : null
}

const opciones = (v: unknown): OpcionesPosicion[] | null =>
  Array.isArray(v)
    ? POSICIONES.map((posicion) => ({
        posicion,
        datos: datosPosicion(v.find((o): o is Objeto => esObjeto(o) && o.posicion === posicion)),
      }))
    : null

function pickRate({ pickRate: valor, basePickRate: base }: Objeto): PickRate | null {
  if (!esCantidad(base)) return null
  if (base === 0) return { valor: null, base }
  return esWinrate(valor) ? { valor, base } : null
}

function banRate({ banRate: valor, partidasConBaneo: baneos, partidasConDatoDeBaneos: conDato, motivoSinBanRate: motivo }: Objeto): BanRate | null {
  if (motivo === 'SIN_DATOS' || motivo === 'FILTRO_DE_RANGO') return { motivo }
  if (!esWinrate(valor) || !esEntero(conDato, 1, Number.MAX_SAFE_INTEGER) || !esEntero(baneos, 0, conDato)) return null
  return { valor, baneos, conDato }
}

function categoria(v: unknown): Categoria {
  if (!esObjeto(v)) return { motivo: 'NO_DISPONIBLE' }
  const { motivo, puntaje, campeonesComparados: comparados, usaBanRate } = v
  if (motivo === 'MUESTRA_INSUFICIENTE' || motivo === 'POCOS_COMPARABLES') return { motivo }
  const letra = LETRAS.find((l) => l === v.letra)
  if (!letra || typeof usaBanRate !== 'boolean' || !esWinrate(puntaje) || !esEntero(comparados, 1, Number.MAX_SAFE_INTEGER)) return { motivo: 'NO_DISPONIBLE' }
  return { letra, puntaje, comparados, usaBanRate }
}

/** El cuerpo ya revisado; null si no es el de las estadísticas de ese campeón. */
export function leerEstadisticas(cuerpo: unknown, campeonId: number): EstadisticasCampeon | null {
  if (!esObjeto(cuerpo) || cuerpo.campeonId !== campeonId) return null
  const cuenta = recuento(cuerpo)
  const { partidasMuestra, rol } = cuerpo
  if (!cuenta || !esEntero(partidasMuestra, 0, cuenta.partidas)) return null
  const items = esObjeto(cuerpo.items) ? cuerpo.items : {}
  const completos = items.completosDisponibles === true
  return {
    ...cuenta,
    partidasMuestra,
    pickRate: pickRate(cuerpo),
    banRate: banRate(cuerpo),
    categoria: categoria(cuerpo.categoria),
    rol: typeof rol === 'string' && ROLES.has(rol) ? rol : null,
    runas: bloque(cuerpo.runas, runas),
    hechizos: bloque(cuerpo.hechizos, hechizos),
    habilidades: bloque(cuerpo.habilidades, habilidades),
    iniciales: bloque(items.iniciales, iniciales),
    cores: completos ? cores(items.cores) : null,
    caminos: caminos(completos ? items.caminos : null),
    opciones: completos ? opciones(items.opciones) : null,
  }
}

/** GET /campeones/{id}/estadisticas: solo se envían los filtros con valor. */
export async function obtenerEstadisticasCampeon(
  campeonId: number,
  { rol, tier, region }: FiltrosCampeon,
  signal?: AbortSignal,
): Promise<EstadisticasCampeon> {
  const parametros = new URLSearchParams()
  if (rol) parametros.set('rol', rol)
  if (tier) parametros.set('tier', tier)
  if (region) parametros.set('region', region)
  const consulta = parametros.size > 0 ? `?${parametros}` : ''
  const cuerpo = await apiGet<unknown>(`/campeones/${encodeURIComponent(campeonId)}/estadisticas${consulta}`, signal)
  const estadisticas = leerEstadisticas(cuerpo, campeonId)
  if (!estadisticas) throw new ApiError(200, RESPUESTA_INVALIDA)
  return estadisticas
}
