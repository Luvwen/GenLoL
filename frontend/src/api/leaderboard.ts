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
}

/** Una página del leaderboard Apex. Nunca se envía rol ni campeón: todavía no hay filtros por jugador. */
export function obtenerLeaderboard({ cola, region, pagina }: ParametrosLeaderboard, signal?: AbortSignal) {
  const parametros = new URLSearchParams({ cola, pagina: String(pagina) })
  if (region && region !== 'todas') parametros.set('region', region)
  return apiGet<Leaderboard>(`/leaderboard?${parametros}`, signal)
}
