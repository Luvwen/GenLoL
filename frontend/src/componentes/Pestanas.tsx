import { useRef, type KeyboardEvent, type ReactNode } from 'react'

export type Pestana = { id: string; texto: string }

/**
 * Lista de pestañas con el patrón ARIA tablist: una sola pestaña en el orden de tabulación, flechas,
 * Inicio y Fin cambian y enfocan (KAN-48, KAN-49). El panel lo pone el llamador con `idPanel`.
 * `extra` (KAN-84) va en la misma barra, después de las pestañas y fuera del tablist (p. ej. un enlace).
 */
export function Pestanas({
  etiqueta,
  pestanas,
  activa,
  onCambio,
  idPanel,
  extra,
}: {
  etiqueta: string
  pestanas: readonly Pestana[]
  /** Índice de la pestaña activa. */
  activa: number
  onCambio: (indice: number) => void
  idPanel: string
  extra?: ReactNode
}) {
  const botones = useRef<(HTMLButtonElement | null)[]>([])

  const elegir = (indice: number) => {
    onCambio(indice)
    botones.current[indice]?.focus()
  }

  // Se parte de la pestaña que recibió la tecla (no de la activa del último render): dos flechas
  // seguidas, antes de que el estado se actualice, avanzan dos pestañas.
  const alTeclear = (e: KeyboardEvent<HTMLButtonElement>, desde: number) => {
    const n = pestanas.length
    const destino =
      e.key === 'ArrowRight' ? (desde + 1) % n
      : e.key === 'ArrowLeft' ? (desde - 1 + n) % n
      : e.key === 'Home' ? 0
      : e.key === 'End' ? n - 1
      : null
    if (destino === null) return
    e.preventDefault()
    elegir(destino)
  }

  const lista = (
    <div className={extra ? 'pestanas__lista' : 'pestanas'} role="tablist" aria-label={etiqueta}>
      {pestanas.map((p, i) => (
        <button
          key={p.id}
          ref={(el) => {
            botones.current[i] = el
          }}
          id={p.id}
          type="button"
          role="tab"
          aria-selected={i === activa}
          aria-controls={idPanel}
          tabIndex={i === activa ? 0 : -1}
          className="pestanas__pestana"
          onClick={() => elegir(i)}
          onKeyDown={(e) => alTeclear(e, i)}
        >
          {p.texto}
        </button>
      ))}
    </div>
  )
  if (!extra) return lista
  return (
    <div className="pestanas">
      {lista}
      {extra}
    </div>
  )
}
