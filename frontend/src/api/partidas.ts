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

/** Un rasgo de estilo frente a la media del personaje y Rol; la diferencia ya viene orientada (positiva = mejor). */
export type Rasgo = { rasgo: string; valor: number; media: number; diferenciaPorcentual: number; muestra: number }

/** CLASIFICADO: hubo con qué comparar (las listas pueden venir vacías). SIN_DATOS: no hay con qué comparar. */
export type Rasgos = { estado: 'CLASIFICADO' | 'SIN_DATOS'; fortalezas: Rasgo[]; puntosDebiles: Rasgo[] }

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
  /** Desde KAN-31; una API anterior no lo manda. */
  rasgos?: Rasgos
  /** KAN-47. Ids de Data Dragon; null (o ausentes) en Partidas guardadas antes de KAN-45. */
  items?: (number | null)[]
  hechizo1?: number | null
  hechizo2?: number | null
  runaPrincipal?: number | null
  estiloSecundario?: number | null
  nivelCampeon?: number | null
  duo?: boolean
}

/** Un equipo de la Partida (KAN-47): resultado y kills salen de sus Participantes; objetivos null si no hay dato. */
export type Equipo = {
  equipo: number
  gano: boolean
  asesinatos: number
  torres: number | null
  inhibidores: number | null
  dragones: number | null
  heraldos: number | null
  barones: number | null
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
  /** Desde KAN-47; una API anterior no lo manda y se arma con los Participantes. */
  equipos?: Equipo[]
  participantes: Participante[]
}

/** Mismo formato que valida el servidor (LecturaController): solo Partidas ya guardadas. */
export const ID_PARTIDA = /^[A-Z0-9]{2,5}_[0-9]{1,15}$/

export const obtenerPartida = (id: string, signal?: AbortSignal) => apiGet<Partida>(`/partidas/${segmento(id)}`, signal)
