import { useCallback, useState } from 'react'

/** Preferencia del menú lateral (KAN-88). Solo se guarda un booleano: "true" o "false". */
export const CLAVE_BARRA_COLAPSADA = 'genlol.barraLateral.colapsada'

/** Colapsada solo si el valor guardado es exactamente "true"; cualquier otra cosa vale expandida. */
export function leerColapsada(): boolean {
  try {
    return localStorage.getItem(CLAVE_BARRA_COLAPSADA) === 'true'
  } catch {
    return false
  }
}

export function usePreferenciaBarraLateral(): [boolean, () => void] {
  const [colapsada, setColapsada] = useState<boolean>(leerColapsada)
  const alternar = useCallback(() => {
    setColapsada((actual) => {
      const nueva = !actual
      try {
        localStorage.setItem(CLAVE_BARRA_COLAPSADA, String(nueva))
      } catch {
        // Sin almacenamiento: la preferencia vale solo para esta visita.
      }
      return nueva
    })
  }, [])
  return [colapsada, alternar]
}
