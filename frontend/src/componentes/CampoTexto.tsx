import { useId, type InputHTMLAttributes } from 'react'

type Props = InputHTMLAttributes<HTMLInputElement> & {
  etiqueta: string
  error?: string
  ayuda?: string
}

export function CampoTexto({ etiqueta, error, ayuda, id, className, ...resto }: Props) {
  const generado = useId()
  const idCampo = id ?? generado
  const idDescripcion = `${idCampo}-descripcion`
  const descripcion = error ?? ayuda
  return (
    <div className={['campo', className].filter(Boolean).join(' ')}>
      <label className="campo__etiqueta" htmlFor={idCampo}>
        {etiqueta}
      </label>
      <input
        id={idCampo}
        className="campo__entrada"
        aria-invalid={error ? true : undefined}
        aria-describedby={descripcion ? idDescripcion : undefined}
        {...resto}
      />
      {descripcion && (
        <p id={idDescripcion} className={error ? 'campo__error' : 'campo__ayuda'}>
          {descripcion}
        </p>
      )}
    </div>
  )
}
