import { useIdioma } from '../i18n/idioma'
import { Busqueda } from './Busqueda'

export function Inicio() {
  const { t } = useIdioma()
  return (
    <div className="inicio">
      <h1 className="inicio__marca">{t('app.nombre')}</h1>
      <p className="inicio__lema">{t('app.lema')}</p>
      <Busqueda />
    </div>
  )
}
