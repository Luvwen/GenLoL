import type { MetricaDesglose } from '../api/partidas'
import { formatoNumero } from '../formato'
import { useIdioma } from '../i18n/idioma'
import { Desglose } from './Desglose'

/** Datos ficticios y fijos: no corresponden a ningún jugador real. */
export const NOTA_EJEMPLO = 7.8
export const DESGLOSE_EJEMPLO: MetricaDesglose[] = [
  { metrica: 'KDA', valor: 4.2, referencia: 2.6 },
  { metrica: 'PARTICIPACION_KILLS', valor: 0.64, referencia: 0.48 },
  { metrica: 'PORCENTAJE_DANO', valor: 0.27, referencia: 0.2 },
  { metrica: 'ORO_POR_MINUTO', valor: 412, referencia: 395 },
  { metrica: 'CS_POR_MINUTO', valor: 6.1, referencia: 6.8 },
  { metrica: 'VISION', valor: 18, referencia: 24 },
  { metrica: 'OBJETIVOS', valor: 5400, referencia: 4100 },
]

/** Sección "Qué es la Nota" de la homepage (KAN-51), con un Desglose de ejemplo. */
export function QueEsLaNota() {
  const { t, idioma } = useIdioma()
  return (
    <section className="que-es-nota" aria-labelledby="que-es-nota-titulo">
      <h2 id="que-es-nota-titulo" className="que-es-nota__titulo">
        {t('nota.titulo')}
      </h2>
      <p className="que-es-nota__texto">{t('nota.explicacion')}</p>
      <p className="que-es-nota__texto">{t('nota.desglose')}</p>
      <div className="que-es-nota__ejemplo">
        <p className="que-es-nota__cabecera">
          <span>{t('nota.ejemplo')}</span>
          <span className="que-es-nota__valor">
            {t('nota.valor').replace('{nota}', formatoNumero(NOTA_EJEMPLO, idioma, 1))}
          </span>
        </p>
        <Desglose metricas={DESGLOSE_EJEMPLO} />
      </div>
    </section>
  )
}
