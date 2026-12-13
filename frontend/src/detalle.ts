import type { Equipo, Participante, Partida } from './api/partidas'
import type { RiotId } from './riotId'

/*
 * Lógica pura del detalle v2 (KAN-49): equipos (de la API o armados con los Participantes en una
 * respuesta vieja) y el ancho acotado de la barra de daño.
 */

/** Pestañas del contenido de una Partida. `equipos` se ve como "Resumen"; el valor queda para no romper enlaces. */
export const VISTAS = ['equipos', 'rasgos', 'build'] as const
export type Vista = (typeof VISTAS)[number]
export const esVista = (v: string | null): v is Vista => VISTAS.some((vista) => vista === v)

/** El Participante con ese Riot ID, sin distinguir mayúsculas. */
export function participanteDe(partida: Partida, { nombre, etiqueta }: RiotId): Participante | undefined {
  const igual = (a: string, b: string) => a.localeCompare(b, undefined, { sensitivity: 'accent' }) === 0
  return partida.participantes.find((p) => igual(p.nombre, nombre) && igual(p.etiqueta, etiqueta))
}

/** Los dos equipos en orden (100, 200). Sin `equipos` en la respuesta, resultado y kills salen de los Participantes. */
export function equiposDe(partida: Partida): Equipo[] {
  if (partida.equipos && partida.equipos.length > 0) return partida.equipos.toSorted((a, b) => a.equipo - b.equipo)
  const ids = [...new Set(partida.participantes.map((p) => p.equipo))].toSorted((a, b) => a - b)
  return ids.map((equipo) => {
    const suyos = partida.participantes.filter((p) => p.equipo === equipo)
    return {
      equipo,
      gano: suyos.some((p) => p.gano),
      asesinatos: suyos.reduce((total, p) => total + p.asesinatos, 0),
      torres: null,
      inhibidores: null,
      dragones: null,
      heraldos: null,
      barones: null,
    }
  })
}

/**
 * Ancho de la barra de daño en %, relativo al que más daño hizo en la Partida. Siempre entre 0 y
 * 100; cualquier valor no finito (NaN, Infinity) o un máximo de 0 da 0.
 */
export function anchoDano(dano: number, maximo: number): number {
  if (!Number.isFinite(dano) || !Number.isFinite(maximo) || maximo <= 0 || dano <= 0) return 0
  return Math.min(100, Math.max(0, (dano / maximo) * 100))
}
