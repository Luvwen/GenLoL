import { useState } from 'react'

/**
 * Numera los valores distintos que va tomando `valor` (0, 1, 2…): cada revalidación del loader trae
 * otra promesa, y lo que depende de "una carga nueva" (historial, columna lateral) usa este número.
 */
export function useGeneracion(valor: unknown): number {
  const [visto, setVisto] = useState({ valor, generacion: 0 })
  if (visto.valor !== valor) {
    const siguiente = { valor, generacion: visto.generacion + 1 }
    setVisto(siguiente)
    return siguiente.generacion
  }
  return visto.generacion
}
