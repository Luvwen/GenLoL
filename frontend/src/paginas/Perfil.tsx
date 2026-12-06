import { useParams } from 'react-router'
import { useIdioma } from '../i18n/idioma'
import { esRegion } from '../regiones'
import { riotIdDeRuta } from '../riotId'
import { NoEncontrada } from './NoEncontrada'

/** Pantalla de Perfil. Por ahora solo la cabecera: el historial llega con KAN-23. */
export function Perfil() {
  const { t } = useIdioma()
  const { region, riotId } = useParams()
  const id = riotId ? riotIdDeRuta(riotId) : null
  if (!id || !esRegion(region)) return <NoEncontrada />
  return (
    <div className="perfil">
      <h1 className="perfil__nombre">
        {id.nombre}
        <span className="perfil__etiqueta">#{id.etiqueta}</span>
      </h1>
      <p className="perfil__nota">{t('perfil.proximamente')}</p>
    </div>
  )
}
