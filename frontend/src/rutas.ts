import { segmento } from './api/cliente'
import type { CodigoRegion } from './regiones'
import { riotIdEnRuta, type RiotId } from './riotId'

export const rutaPerfil = (region: CodigoRegion, riotId: RiotId) =>
  `/perfil/${segmento(region)}/${segmento(riotIdEnRuta(riotId))}`

/** Detalle de Partida; con jugador, abre el Desglose de ese Participante. */
export const rutaPartida = (id: string, jugador?: RiotId) =>
  `/partida/${segmento(id)}${jugador ? `?jugador=${segmento(riotIdEnRuta(jugador))}` : ''}`
