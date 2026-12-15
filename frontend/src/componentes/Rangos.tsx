import { useEffect, useRef, useState } from 'react'
import { obtenerRangos, type RangoParticipante } from '../api/partidas'
import type { Clave } from '../i18n/es'
import { tierDe, type Tier } from './InsigniaRango'

/** Estado del pedido de rangos de los 10 jugadores (KAN-80). */
export type EstadoRangos =
  | { tipo: 'cargando' }
  | { tipo: 'error' }
  | { tipo: 'listo'; rangos: Map<number, RangoParticipante> }

export type CargarRangos = (id: string, signal?: AbortSignal) => Promise<RangoParticipante[]>

const CLAVE_TIER: Record<Tier, Clave> = {
  hierro: 'rango.hierro',
  bronce: 'rango.bronce',
  plata: 'rango.plata',
  oro: 'rango.oro',
  platino: 'rango.platino',
  esmeralda: 'rango.esmeralda',
  diamante: 'rango.diamante',
  maestro: 'rango.maestro',
  'gran-maestro': 'rango.granMaestro',
  retador: 'rango.retador',
}

/** Master y superiores no tienen división. */
const SIN_DIVISION: readonly Tier[] = ['maestro', 'gran-maestro', 'retador']

/** Clave de texto del tier de Riot y si lleva división; null si no es un tier conocido. */
export function claveDeTier(tier: string | null): { clave: Clave; division: boolean } | null {
  const t = tierDe(tier)
  return t ? { clave: CLAVE_TIER[t], division: !SIN_DIVISION.includes(t) } : null
}

/**
 * Pide los rangos una sola vez por Partida, cuando `activo` (la pestaña Equipos está abierta): no al montar el
 * detalle. El resultado queda en el estado de quien llama, así que sobrevive al cambio de pestaña. Si la
 * pestaña se cierra con el pedido en vuelo, se cancela y se repite al reabrirla. Un fallo no se reintenta solo.
 */
export function useRangos(partidaId: string, activo: boolean, cargar: CargarRangos = obtenerRangos): EstadoRangos {
  const [resultado, setResultado] = useState<{ id: string; estado: EstadoRangos } | null>(null)
  const actual = resultado?.id === partidaId ? resultado.estado : null
  const resuelto = actual !== null && actual.tipo !== 'cargando'
  // Una función inline no debe cancelar y repetir el pedido: se lee desde un ref.
  const cargarRef = useRef(cargar)
  useEffect(() => {
    cargarRef.current = cargar
  })

  useEffect(() => {
    if (!activo || resuelto) return
    const control = new AbortController()
    cargarRef.current(partidaId, control.signal).then(
      (lista) => {
        if (control.signal.aborted) return
        // Una respuesta que no es una lista (API vieja o proxy) cuenta como fallo.
        const estado: EstadoRangos = Array.isArray(lista)
          ? { tipo: 'listo', rangos: new Map(lista.map((r) => [r.posicion, r])) }
          : { tipo: 'error' }
        setResultado({ id: partidaId, estado })
      },
      () => {
        if (!control.signal.aborted) setResultado({ id: partidaId, estado: { tipo: 'error' } })
      },
    )
    return () => control.abort()
  }, [partidaId, activo, resuelto])

  return actual ?? { tipo: 'cargando' }
}
