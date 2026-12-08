import type { ButtonHTMLAttributes } from 'react'

type Props = ButtonHTMLAttributes<HTMLButtonElement> & {
  variante?: 'primario' | 'secundario'
  cargando?: boolean
}

export function Boton({ variante = 'primario', cargando = false, disabled, children, className, ...resto }: Props) {
  return (
    <button
      type="button"
      {...resto}
      className={['boton', `boton--${variante}`, className].filter(Boolean).join(' ')}
      disabled={disabled || cargando}
      aria-busy={cargando || undefined}
    >
      {cargando && <span className="spinner spinner--chico" aria-hidden="true" />}
      {children}
    </button>
  )
}
