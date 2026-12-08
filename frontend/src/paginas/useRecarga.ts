import { useCallback, useEffect, useRef, useState } from 'react'
import { useRevalidator } from 'react-router'

/**
 * Recarga de los datos de una ruta (Reintentar, Actualizar) con su espera visible (KAN-62).
 *
 * Devuelve el motivo de la recarga mientras se espera y la función para pedirla. La espera termina
 * cuando el router entrega datos nuevos (otra identidad de `datos`). Si una navegación de solo query
 * (cambiar de pestaña, atrás/adelante) aborta la revalidación, esos datos no llegan nunca: al volver
 * el revalidador a reposo sin ellos, se vuelve a pedir, como hacía antes el efecto de cada página.
 */
export function useRecarga<M extends string>(datos: unknown): [M | null, (motivo: M) => void] {
  const { revalidate, state } = useRevalidator()
  const [pedida, setPedida] = useState<{ datos: unknown; motivo: M } | null>(null)
  const esperando = pedida !== null && pedida.datos === datos
  const vioCarga = useRef(false)

  useEffect(() => {
    if (!esperando) {
      vioCarga.current = false
      return
    }
    if (state === 'loading') vioCarga.current = true
    else if (vioCarga.current) {
      // Terminó sin datos nuevos: la revalidación se interrumpió.
      vioCarga.current = false
      void revalidate()
    }
  }, [esperando, state, revalidate])

  const recargar = useCallback(
    (motivo: M) => {
      setPedida({ datos, motivo })
      void revalidate()
    },
    [datos, revalidate],
  )

  return [esperando ? pedida.motivo : null, recargar]
}
