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

export function ErrorEstado({ texto, onReintentar }: { texto?: string; onReintentar?: () => void }) {
  const { t } = useIdioma()
  return (
    <div className="estado estado--error" role="alert">
      <p>{texto ?? t('estado.error')}</p>
      {onReintentar && (
        <Boton variante="secundario" onClick={onReintentar}>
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
