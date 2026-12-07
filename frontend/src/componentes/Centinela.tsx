import { useEffect, useRef } from 'react'

/**
 * Marca invisible al final del listado (KAN-48): avisa cuando entra en pantalla (con 300 px de
 * margen) para pedir la página siguiente. Se vuelve a observar cuando cambia `version` (cada página
 * nueva): si sigue a la vista porque la página fue corta, avisa de nuevo. Sin IntersectionObserver
 * no hace nada y queda el botón "Cargar más".
 */
export function Centinela({ onVisible, version, activo }: { onVisible: () => void; version: number; activo: boolean }) {
  const ref = useRef<HTMLDivElement>(null)
  const callback = useRef(onVisible)
  useEffect(() => {
    callback.current = onVisible
  })

  useEffect(() => {
    const el = ref.current
    if (!el || !activo || typeof IntersectionObserver === 'undefined') return
    const observador = new IntersectionObserver(
      (entradas) => {
        if (entradas.some((e) => e.isIntersecting)) callback.current()
      },
      { rootMargin: '300px 0px' },
    )
    observador.observe(el)
    return () => observador.disconnect()
  }, [activo, version])

  return <div ref={ref} className="centinela" aria-hidden="true" />
}
