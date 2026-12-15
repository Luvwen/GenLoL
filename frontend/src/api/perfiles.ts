import { apiGet, apiPost, segmento } from './cliente'
import type { CodigoRegion } from '../regiones'
import { riotIdEnRuta, type RiotId } from '../riotId'
import type { Rasgo } from './partidas'

export type EstadoNota = 'EVALUADA' | 'ABANDONO' | 'REMAKE' | 'COLA_NO_EVALUABLE' | 'PENDIENTE'

export type Cola = { id: number; nombre: string; evaluable: boolean }

export type PartidaResumen = {
  id: string
  cola: Cola
  inicio: string
  duracionSegundos: number
  campeonId: number
  rol: string | null
  gano: boolean
  asesinatos: number
  muertes: number
  asistencias: number
  nota: number | null
  puesto: number | null
  estado: EstadoNota
  marcada: boolean
  /** KAN-46. Ids de Data Dragon; en Partidas guardadas antes de KAN-45 vienen en null. 7 slots (6 = baratija). */
  items?: (number | null)[]
  hechizo1?: number | null
  hechizo2?: number | null
  runaPrincipal?: number | null
  estiloSecundario?: number | null
  nivelCampeon?: number | null
  csPorMinuto?: number | null
  /** Participación en kills, de 0 a 100. */
  kp?: number | null
  dano?: number
  participantes?: ParticipanteResumen[]
}

/** Un jugador de una Partida del historial: Riot ID, campeón, equipo y si fue duo probable. */
export type ParticipanteResumen = { campeonId: number; equipo: number; nombre: string; etiqueta: string; duo: boolean }

export type Pagina<T> = { items: T[]; pagina: number; tamano: number; hayMas: boolean }

export type Perfil = {
  nombre: string
  etiqueta: string
  region: CodigoRegion
  ultimaActualizacion: string | null
  proximaActualizacion: string | null
  historial: Pagina<PartidaResumen>
  /** De la Partida más reciente guardada; null sin dato (KAN-39). */
  iconoId?: number | null
  nivel?: number | null
  /** Rango actual por cola, dentro de la temporada en curso. */
  rangos?: Rango[]
  /** Rango final de cada temporada terminada con registros, de la más nueva a la más vieja. */
  temporadas?: RangoTemporada[]
}

export type Rango = {
  cola: Cola
  tier: string
  division: string | null
  lp: number
  victorias: number
  derrotas: number
  registradoEn: string
}

export type RangoTemporada = { temporada: string; nombre: string; cola: Cola; tier: string; division: string | null; lp: number }

const base = (region: CodigoRegion, riotId: RiotId) => `/perfiles/${segmento(region)}/${segmento(riotIdEnRuta(riotId))}`

/** Perfil y primera página del historial; si el Perfil es nuevo, el servidor lo importa (puede tardar). */
export const obtenerPerfil = (region: CodigoRegion, riotId: RiotId, signal?: AbortSignal) =>
  apiGet<Perfil>(base(region, riotId), signal)

/** Pestañas de cola del historial (KAN-48): lista cerrada, igual que la que acepta el servidor. */
export const COLAS_HISTORIAL = [420, 440, 400, 450] as const
export type ColaHistorial = (typeof COLAS_HISTORIAL)[number]

/** Filtros combinables del historial (KAN-46); undefined = sin filtro. */
export type FiltrosHistorial = { cola?: ColaHistorial; campeon?: number; rol?: string }

/** Una página del historial de un Perfil ya guardado (nunca importa). */
export function obtenerHistorial(
  region: CodigoRegion,
  riotId: RiotId,
  pagina: number,
  filtros: FiltrosHistorial = {},
  signal?: AbortSignal,
) {
  const parametros = new URLSearchParams({ pagina: String(pagina), tamano: String(TAMANO_PAGINA) })
  if (filtros.cola !== undefined) parametros.set('cola', String(filtros.cola))
  if (filtros.campeon !== undefined) parametros.set('campeon', String(filtros.campeon))
  if (filtros.rol !== undefined) parametros.set('rol', filtros.rol)
  return apiGet<Pagina<PartidaResumen>>(`${base(region, riotId)}/partidas?${parametros}`, signal)
}

/** Rasgos del jugador con un personaje (KAN-32). Con DATOS_INSUFICIENTES: rol null, 0 Partidas y listas vacías. */
export type RasgosPersonaje = {
  estado: 'OK' | 'DATOS_INSUFICIENTES'
  campeonId: number
  rol: string | null
  partidasUsadas: number
  fortalezas: Rasgo[]
  puntosDebiles: Rasgo[]
}

/** Mismo formato que valida el servidor: id numérico de personaje, positivo y sin ceros a la izquierda. */
export const ID_CAMPEON = /^[1-9][0-9]{0,4}$/

/** Rasgos por personaje de un Perfil ya guardado (nunca importa). */
export const obtenerRasgosPersonaje = (region: CodigoRegion, riotId: RiotId, campeonId: number, signal?: AbortSignal) =>
  apiGet<RasgosPersonaje>(`${base(region, riotId)}/personajes/${segmento(String(campeonId))}/rasgos`, signal)

export type ResultadoActualizacion = { partidasNuevas: number; proximaActualizacion: string }

/** Actualización a demanda (KAN-14): 429 EN_ESPERA con Retry-After durante el cooldown. */
export const actualizarPerfil = (region: CodigoRegion, riotId: RiotId, signal?: AbortSignal) =>
  apiPost<ResultadoActualizacion>(`${base(region, riotId)}/actualizar`, signal)

/** Colas con rango (League-v4): lista cerrada para el selector, el gráfico y los resúmenes (KAN-42). */
export const COLAS_RANGO = [420, 440] as const
export type ColaRango = (typeof COLAS_RANGO)[number]

export type ResumenCampeon = {
  campeonId: number
  partidas: number
  victorias: number
  winrate: number
  kda: number
  notaPromedio: number | null
  /** Promedios por Partida (KAN-57). */
  asesinatosPromedio: number
  muertesPromedio: number
  asistenciasPromedio: number
  csPromedio: number
  /** Null si la duración suma 0. */
  csPorMinuto: number | null
}

export type CompaneroFrecuente = { nombre: string; etiqueta: string; partidas: number; victorias: number; winrate: number }

export type Resumen = { campeones: ResumenCampeon[]; jugasteCon: CompaneroFrecuente[] }

export type PuntoLp = { fecha: string; tier: string; division: string | null; lp: number }

/** Períodos del gráfico de LP en días (KAN-77): 24 h, 7 d y 30 d. Coincide con la lista cerrada del servidor. */
export const PERIODOS_LP = [1, 7, 30] as const
export type PeriodoLp = (typeof PERIODOS_LP)[number]
export const PERIODO_LP_POR_DEFECTO: PeriodoLp = 30

/** Campeones y "jugaste con" de la temporada en curso para una cola (KAN-40). Nunca importa. */
/** Resumen de la temporada; sin cola, todas (el historial también lo pide por sus pestañas, KAN-58). */
export const obtenerResumen = (region: CodigoRegion, riotId: RiotId, cola: ColaRango | ColaHistorial | undefined, signal?: AbortSignal) =>
  apiGet<Resumen>(`${base(region, riotId)}/resumen${cola === undefined ? '' : `?cola=${cola}`}`, signal)

/** Serie de LP del período (1, 7 o 30 días), de la más vieja a la más nueva (KAN-40, KAN-77). Nunca importa. */
export const obtenerSerieLp = (region: CodigoRegion, riotId: RiotId, cola: ColaRango, dias: PeriodoLp, signal?: AbortSignal) =>
  apiGet<PuntoLp[]>(`${base(region, riotId)}/lp?cola=${cola}&dias=${dias}`, signal)

/** Coincide con el tamaño por defecto del servidor, que es el de la primera página del Perfil. */
export const TAMANO_PAGINA = 20
