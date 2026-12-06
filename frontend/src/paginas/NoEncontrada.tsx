import { Link } from 'react-router'
import { useIdioma } from '../i18n/idioma'

export function NoEncontrada() {
  const { t } = useIdioma()
  return (
    <div className="pagina-centrada">
      <h1>{t('noEncontrada.titulo')}</h1>
      <Link className="enlace" to="/">
        {t('noEncontrada.volver')}
      </Link>
    </div>
  )
}
