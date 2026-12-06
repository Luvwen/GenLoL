import { apiGet, segmento } from './cliente'
import type { CodigoRegion } from '../regiones'
import { riotIdEnRuta, type RiotId } from '../riotId'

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
