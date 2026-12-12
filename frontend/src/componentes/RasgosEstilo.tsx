import type { Rasgo, Rasgos } from '../api/partidas'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { formatoPorcentaje } from '../formato'

/** Catálogo cerrado: los nombres salen de las traducciones, nunca de texto del servidor. */
const RASGOS = ['CS_10', 'PRESION_TEMPRANA', 'VISION_COLOCADA', 'VISION_NEGADA', 'PARTICIPACION_KILLS', 'KILLS_BAJO_TORRE', 'MUERTES']

/**
 * Fortalezas y Puntos débiles de estilo frente a la media del personaje y Rol (KAN-33). Son
 * descriptivos: no influyen en la Nota. El lado se indica con texto e icono, no solo con color.
 *
 * @param nivel nivel de los encabezados de cada lado: uno debajo del título de la sección que lo contiene
 */
export function RasgosEstilo({ rasgos, nivel = 4 }: { rasgos: Rasgos; nivel?: 3 | 4 | 5 }) {
  const { t } = useIdioma()
  const vacias = rasgos.fortalezas.length === 0 && rasgos.puntosDebiles.length === 0
  return (
    <div className="rasgos">
      <p className="detalle__ayuda">{t('rasgos.ayuda')}</p>
      {rasgos.estado === 'SIN_DATOS' ? (
        <p className="rasgos__estado">{t('rasgos.sinDatos')}</p>
      ) : vacias ? (
        <p className="rasgos__estado">{t('rasgos.sinDestacados')}</p>
      ) : (
        <div className="rasgos__lados">
          <Lado lado="fortaleza" titulo={t('rasgos.fortalezas')} lista={rasgos.fortalezas} nivel={nivel} />
          <Lado lado="debil" titulo={t('rasgos.puntosDebiles')} lista={rasgos.puntosDebiles} nivel={nivel} />
        </div>
      )}
    </div>
  )
}

function Lado({ lado, titulo, lista, nivel }: { lado: 'fortaleza' | 'debil'; titulo: string; lista: Rasgo[]; nivel: 3 | 4 | 5 }) {
  const Titulo = `h${nivel}` as const
  const { t } = useIdioma()
  return (
    <div className={`rasgos__lado rasgos__lado--${lado}`}>
      <Titulo className="rasgos__titulo">
        <span aria-hidden="true" className="rasgos__icono">
          {lado === 'fortaleza' ? '▲' : '▼'}
        </span>{' '}
        {titulo}
      </Titulo>
      {lista.length === 0 ? (
        <p className="rasgos__ninguno">{t('rasgos.ninguno')}</p>
      ) : (
        <ul className="rasgos__lista">
          {lista.map((r) => (
            <ItemRasgo key={r.rasgo} rasgo={r} />
          ))}
        </ul>
      )}
    </div>
  )
}

function ItemRasgo({ rasgo: r }: { rasgo: Rasgo }) {
  const { t, idioma } = useIdioma()
  const conocido = RASGOS.includes(r.rasgo)
  const cuanto = formatoPorcentaje(Math.abs(r.diferenciaPorcentual) / 100, idioma)
  return (
    <li className="rasgos__item">
      <span className="rasgos__nombre">{t(conocido ? (`rasgo.${r.rasgo}` as Clave) : 'rasgo.desconocido')}</span>
      <span className="rasgos__diferencia">{t(claveDiferencia(r, conocido)).replace('{valor}', cuanto)}</span>
    </li>
  )
}

/**
 * La diferencia llega orientada (positiva = mejor). Se describe por el valor crudo: en "muere poco"
 * mejor es morir menos, así que −92 se lee "muere un 92 % más que la media". Un rasgo desconocido
 * (versión nueva del servidor) se nombra con un texto genérico y usa "mejor/peor" para no adivinar el sentido.
 */
function claveDiferencia(r: Rasgo, conocido: boolean): Clave {
  const mejor = r.diferenciaPorcentual >= 0
  if (!conocido) return mejor ? 'rasgos.mejor' : 'rasgos.peor'
  if (r.rasgo === 'MUERTES') return mejor ? 'rasgos.muereMenos' : 'rasgos.muereMas'
  return mejor ? 'rasgos.mas' : 'rasgos.menos'
}
