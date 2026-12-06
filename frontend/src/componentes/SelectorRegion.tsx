import { useId } from 'react'
import { useIdioma } from '../i18n/idioma'
import { REGIONES, esRegion, guardarRegion, type CodigoRegion } from '../regiones'

type Props = {
  valor: CodigoRegion
  onCambio: (region: CodigoRegion) => void
}

/** Selector de región: lista cerrada y la elección queda guardada para la próxima visita. */
export function SelectorRegion({ valor, onCambio }: Props) {
  const { t } = useIdioma()
  const id = useId()
  return (
    <div className="campo campo--region">
      <label className="campo__etiqueta" htmlFor={id}>
        {t('region.etiqueta')}
      </label>
      <select
        id={id}
        className="campo__entrada"
        value={valor}
        onChange={(e) => {
          if (!esRegion(e.target.value)) return
          guardarRegion(e.target.value)
          onCambio(e.target.value)
        }}
      >
        {REGIONES.map((r) => (
          <option key={r.codigo} value={r.codigo}>
            {t(`region.${r.codigo}`)}
          </option>
        ))}
      </select>
    </div>
  )
}
