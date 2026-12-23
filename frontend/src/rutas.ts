import { segmento } from './api/cliente'
import type { CodigoRegion } from './regiones'
import { riotIdEnRuta, type RiotId } from './riotId'

export const rutaPerfil = (region: CodigoRegion, riotId: RiotId) =>
  `/perfil/${segmento(region)}/${segmento(riotIdEnRuta(riotId))}`

/** Rasgos del jugador con un personaje (KAN-34). */
export const rutaPersonaje = (region: CodigoRegion, riotId: RiotId, campeonId: number) =>
  `${rutaPerfil(region, riotId)}/personaje/${segmento(String(campeonId))}`

/** Estadísticas del campeón (KAN-110). */
export const rutaCampeon = (campeonId: number) => `/campeones/${segmento(String(campeonId))}`

/** Detalle de Partida; con jugador, deja elegido a ese Participante. */
export const rutaPartida = (id: string, jugador?: RiotId) =>
  `/partida/${segmento(id)}${jugador ? `?jugador=${segmento(riotIdEnRuta(jugador))}` : ''}`
