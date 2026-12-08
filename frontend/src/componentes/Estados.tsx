import { useIdioma } from '../i18n/idioma'
import { Boton } from './Boton'

export function Cargando({ texto }: { texto?: string }) {
  const { t } = useIdioma()
  return (
    <div className="estado" role="status">
      <span className="spinner" aria-hidden="true" />
      <span>{texto ?? t('estado.cargando')}</span>
    </div>
  )
}

type ErrorProps = { texto?: string; onReintentar?: () => void; reintentarDeshabilitado?: boolean }

export function ErrorEstado({ texto, onReintentar, reintentarDeshabilitado }: ErrorProps) {
  const { t } = useIdioma()
  return (
    <div className="estado estado--error" role="alert">
      <p>{texto ?? t('estado.error')}</p>
      {onReintentar && (
        <Boton variante="secundario" onClick={onReintentar} disabled={reintentarDeshabilitado}>
          {t('estado.reintentar')}
        </Boton>
      )}
    </div>
  )
}

export function Vacio({ texto }: { texto?: string }) {
  const { t } = useIdioma()
  return (
    <div className="estado estado--vacio">
      <p>{texto ?? t('estado.vacio')}</p>
    </div>
  )
}
