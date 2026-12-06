import { segmento } from './api/cliente'
import type { CodigoRegion } from './regiones'
import { riotIdEnRuta, type RiotId } from './riotId'

export const rutaPerfil = (region: CodigoRegion, riotId: RiotId) =>
  `/perfil/${segmento(region)}/${segmento(riotIdEnRuta(riotId))}`

export const rutaPartida = (id: string) => `/partida/${segmento(id)}`
