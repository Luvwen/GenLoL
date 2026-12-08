import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { obtenerHistorial, type FiltrosHistorial, type Pagina, type PartidaResumen } from '../api/perfiles'
import { sinFiltros, unir } from '../historial'
import type { CodigoRegion } from '../regiones'
import type { RiotId } from '../riotId'

export type Historial = {
  /** cargando = primera página en camino; error = falló la primera página. */
  estado: 'cargando' | 'error' | 'listo'
  items: PartidaResumen[]
  hayMas: boolean
  /** Estado de la página siguiente: null si no se está pidiendo nada. */
  mas: null | 'cargando' | 'error'
  cargarMas: () => void
  reintentar: () => void
}

type Acumulado = { clave: string; items: PartidaResumen[]; siguiente: number; hayMas: boolean; mas: Historial['mas'] }

/**
 * Historial con scroll infinito (KAN-48): las páginas se suman debajo, sin repetir Partidas.
 * Sin filtros, la primera página es la que llegó con el Perfil; con filtros se pide aparte.
 * Cambiar un filtro o recargar reinicia la lista. Nunca hay dos pedidos de página en vuelo y un
 * error (429 incluido) no se reintenta solo: espera a que el usuario lo pida.
 */
export function useHistorial({
  region,
  riotId,
  filtros,
  inicial,
  recarga,
}: {
  region: CodigoRegion
  riotId: RiotId
  filtros: FiltrosHistorial
  /** Primera página que llegó con el Perfil; null mientras el Perfil se recarga. */
  inicial: Pagina<PartidaResumen> | null
  recarga: number
}): Historial {
  const [reintentos, setReintentos] = useState(0)
  const clave = `${recarga}|${reintentos}|${filtros.cola ?? ''}|${filtros.campeon ?? ''}|${filtros.rol ?? ''}`
  const usaInicial = sinFiltros(filtros)
  const [acumulado, setAcumulado] = useState<Acumulado | null>(null)
  const [fallo, setFallo] = useState<string | null>(null)
  const enVuelo = useRef<AbortController | null>(null)

  // Lo que hay para esta clave: lo acumulado o, sin filtros, la página del Perfil.
  const vigente = useMemo<Acumulado | null>(
    () =>
      acumulado?.clave === clave
        ? acumulado
        : usaInicial && inicial
          ? { clave, items: inicial.items, siguiente: 1, hayMas: inicial.hayMas, mas: null }
          : null,
    [acumulado, clave, usaInicial, inicial],
  )

  // Con filtros, la primera página se pide aparte.
  const { cola, campeon, rol } = filtros
  useEffect(() => {
    if (usaInicial) return
    const controller = new AbortController()
    obtenerHistorial(region, riotId, 0, { cola, campeon, rol }, controller.signal).then(
      (datos) => {
        // La respuesta de un filtro anterior no pisa la del vigente aunque llegue después (KAN-65).
        if (!controller.signal.aborted) setAcumulado({ clave, items: datos.items, siguiente: 1, hayMas: datos.hayMas, mas: null })
      },
      () => {
        if (!controller.signal.aborted) setFallo(clave)
      },
    )
    return () => controller.abort()
  }, [region, riotId, cola, campeon, rol, usaInicial, clave])

  // Otra clave: el pedido de página en vuelo ya no sirve.
  useEffect(
    () => () => {
      enVuelo.current?.abort()
      enVuelo.current = null
    },
    [clave],
  )

  const cargarMas = useCallback(() => {
    if (!vigente || !vigente.hayMas || vigente.mas === 'cargando' || enVuelo.current) return
    const controller = new AbortController()
    enVuelo.current = controller
    const base = vigente
    setAcumulado({ ...base, mas: 'cargando' })
    obtenerHistorial(region, riotId, base.siguiente, { cola, campeon, rol }, controller.signal).then(
      (datos) => {
        enVuelo.current = null
        setAcumulado((previo) =>
          previo?.clave !== base.clave
            ? previo
            : {
                clave: base.clave,
                items: unir(previo.items, datos.items),
                siguiente: base.siguiente + 1,
                // Una página vacía corta aunque el servidor diga que hay más: sin bucle de pedidos.
                hayMas: datos.hayMas && datos.items.length > 0,
                mas: null,
              },
        )
      },
      () => {
        if (controller.signal.aborted) return
        enVuelo.current = null
        setAcumulado((previo) => (previo?.clave === base.clave ? { ...previo, mas: 'error' } : previo))
      },
    )
  }, [vigente, region, riotId, cola, campeon, rol])

  const reintentar = useCallback(() => setReintentos((n) => n + 1), [])

  if (!vigente) {
    return { estado: fallo === clave ? 'error' : 'cargando', items: [], hayMas: false, mas: null, cargarMas, reintentar }
  }
  return { estado: 'listo', items: vigente.items, hayMas: vigente.hayMas, mas: vigente.mas, cargarMas, reintentar }
}
