import { Link } from 'react-router'
import { useIdioma } from '../i18n/idioma'
import type { Reciente } from '../recientes'
import { rutaPerfil } from '../rutas'
import { Boton } from './Boton'

type Props = {
  recientes: Reciente[]
  onBorrar: () => void
}

/** Búsquedas recientes de este navegador (KAN-51). Sin búsquedas no se muestra nada. */
export function BusquedasRecientes({ recientes, onBorrar }: Props) {
  const { t } = useIdioma()
  if (recientes.length === 0) return null
  return (
    <section className="recientes" aria-labelledby="recientes-titulo">
      <div className="recientes__cabecera">
        <h2 id="recientes-titulo" className="recientes__titulo">
          {t('recientes.titulo')}
        </h2>
        <Boton variante="secundario" className="recientes__borrar" onClick={onBorrar}>
          {t('recientes.borrar')}
        </Boton>
      </div>
      <ul className="recientes__lista">
        {recientes.map(({ region, nombre, tag }) => (
          <li key={`${region}/${nombre}#${tag}`}>
            {/* Texto plano y ruta con segmentos codificados: lo leído del almacenamiento no se interpreta como HTML. */}
            <Link className="recientes__enlace" to={rutaPerfil(region, { nombre, etiqueta: tag })}>
              <span className="recientes__riot-id">
                {nombre}#{tag}
              </span>
              <span className="recientes__region">{t(`region.${region}`)}</span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
