import { apiGet } from './cliente'

/** Regiones con leaderboard Apex (KAN-91): lista cerrada, igual que la que acepta el servidor. */
export const REGIONES_LEADERBOARD = ['la1', 'la2', 'na1', 'br1'] as const
export type RegionLeaderboard = (typeof REGIONES_LEADERBOARD)[number]

export type ColaLeaderboard = 'solo' | 'flex'
export const COLAS_LEADERBOARD: readonly ColaLeaderboard[] = ['solo', 'flex']

/** El rango en una cola; winrate es el porcentaje entero de victorias (0-100). */
export type ColaApex = { tier: string; ligaPuntos: number; victorias: number; derrotas: number; winrate: number }

export type JugadorLeaderboard = {
  rank: number
  nombreJuego: string | null
  etiqueta: string | null
  iconoId: number | null
  region: string
  tier: string
  ligaPuntos: number
  solo: ColaApex | null
  flex: ColaApex | null
  roles: string[]
  campeones: string[]
}

export type Leaderboard = {
  cola: ColaLeaderboard
  region: string | null
  pagina: number
  tamano: number
  total: number
  totalPaginas: number
  actualizadoEn: string | null
  jugadores: JugadorLeaderboard[]
}

export type ParametrosLeaderboard = {
  cola: ColaLeaderboard
  /** 'todas' (o undefined) no envía region. */
  region?: RegionLeaderboard | 'todas'
  pagina: number
  /** Rol de Riot (TOP|JUNGLE|MIDDLE|BOTTOM|UTILITY); sin valor no se envía. */
  rol?: string
  /** Id numérico del campeón; sin valor no se envía. */
  campeon?: number
}

/** Una página del leaderboard Apex. rol y campeón se envían solo si tienen valor (KAN-102). */
export function obtenerLeaderboard({ cola, region, pagina, rol, campeon }: ParametrosLeaderboard, signal?: AbortSignal) {
  const parametros = new URLSearchParams({ cola, pagina: String(pagina) })
  if (region && region !== 'todas') parametros.set('region', region)
  if (rol) parametros.set('rol', rol)
  if (campeon !== undefined) parametros.set('campeon', String(campeon))
  return apiGet<Leaderboard>(`/leaderboard?${parametros}`, signal)
}
