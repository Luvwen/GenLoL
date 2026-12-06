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
}

export type Pagina<T> = { items: T[]; pagina: number; tamano: number; hayMas: boolean }

export type Perfil = {
  nombre: string
  etiqueta: string
  region: CodigoRegion
  ultimaActualizacion: string | null
  proximaActualizacion: string | null
  historial: Pagina<PartidaResumen>
}

const base = (region: CodigoRegion, riotId: RiotId) => `/perfiles/${segmento(region)}/${segmento(riotIdEnRuta(riotId))}`

/** Perfil y primera página del historial; si el Perfil es nuevo, el servidor lo importa (puede tardar). */
export const obtenerPerfil = (region: CodigoRegion, riotId: RiotId, signal?: AbortSignal) =>
  apiGet<Perfil>(base(region, riotId), signal)

/** Una página del historial de un Perfil ya guardado (nunca importa). */
export const obtenerHistorial = (region: CodigoRegion, riotId: RiotId, pagina: number, signal?: AbortSignal) =>
  apiGet<Pagina<PartidaResumen>>(`${base(region, riotId)}/partidas?pagina=${pagina}&tamano=${TAMANO_PAGINA}`, signal)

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

/** Coincide con el tamaño por defecto del servidor, que es el de la primera página del Perfil. */
export const TAMANO_PAGINA = 20
