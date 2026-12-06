import { apiGet, segmento } from './cliente'
import type { Cola, EstadoNota } from './perfiles'

export type Metrica =
  | 'KDA'
  | 'PARTICIPACION_KILLS'
  | 'PORCENTAJE_DANO'
  | 'ORO_POR_MINUTO'
  | 'CS_POR_MINUTO'
  | 'VISION'
  | 'OBJETIVOS'

/** Valor del jugador y referencia (promedio de los demás evaluados de la Partida). */
export type MetricaDesglose = { metrica: string; valor: number; referencia: number }

export type Participante = {
  nombre: string
  etiqueta: string
  equipo: number
  rol: string | null
  campeonId: number
  gano: boolean
  abandono: boolean
  asesinatos: number
  muertes: number
  asistencias: number
  cs: number
  oro: number
  danoCampeones: number
  puntajeVision: number
  danoObjetivos: number
  nota: number | null
  puesto: number | null
  estado: EstadoNota
  desglose: MetricaDesglose[]
}

export type Partida = {
  id: string
  cola: Cola
  inicio: string
  duracionSegundos: number
  versionJuego: string
  remake: boolean
  marcada: boolean
  versionFormula: string | null
  participantes: Participante[]
}

/** Mismo formato que valida el servidor (LecturaController): solo Partidas ya guardadas. */
export const ID_PARTIDA = /^[A-Z0-9]{2,5}_[0-9]{1,15}$/

export const obtenerPartida = (id: string, signal?: AbortSignal) => apiGet<Partida>(`/partidas/${segmento(id)}`, signal)
