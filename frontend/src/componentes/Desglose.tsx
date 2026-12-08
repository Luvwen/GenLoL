import type { MetricaDesglose } from '../api/partidas'
import type { Clave } from '../i18n/es'
import { useIdioma, type Idioma } from '../i18n/idioma'
import { formatoNumero, formatoPorcentaje } from '../formato'

const METRICAS = ['KDA', 'PARTICIPACION_KILLS', 'PORCENTAJE_DANO', 'ORO_POR_MINUTO', 'CS_POR_MINUTO', 'VISION', 'OBJETIVOS']

function formatoMetrica(metrica: string, valor: number, idioma: Idioma): string {
  switch (metrica) {
    case 'PARTICIPACION_KILLS':
    case 'PORCENTAJE_DANO':
      return formatoPorcentaje(valor, idioma)
    case 'KDA':
    case 'CS_POR_MINUTO':
      return formatoNumero(valor, idioma, 1)
    default:
      return formatoNumero(valor, idioma)
  }
}

/** Desglose de la Nota métrica por métrica: valor del jugador frente al promedio del resto. */
export function Desglose({ metricas }: { metricas: MetricaDesglose[] }) {
  const { t, idioma } = useIdioma()
  // Orden fijo de la Fórmula; una métrica desconocida (Fórmula nueva) va al final con su código.
  const ordenadas = [...metricas].sort((a, b) => indice(a.metrica) - indice(b.metrica))
  return (
    <dl className="desglose">
      {ordenadas.map(({ metrica, valor, referencia }) => {
        const tope = Math.max(valor, referencia) || 1
        const conocida = METRICAS.includes(metrica)
        const comparacion = valor > referencia ? 'arriba' : valor < referencia ? 'abajo' : 'igual'
        return (
          <div key={metrica} className="desglose__fila">
            <dt className="desglose__metrica">{conocida ? t(`metrica.${metrica}` as Clave) : metrica}</dt>
            <dd className="desglose__valores">
              <span className={`desglose__valor desglose__valor--${comparacion}`}>{formatoMetrica(metrica, valor, idioma)}</span>
              <span className="desglose__referencia">
                {t('desglose.promedio').replace('{valor}', formatoMetrica(metrica, referencia, idioma))}
              </span>
              <span className="solo-lector">{t(`desglose.${comparacion}`)}</span>
            </dd>
            {/* Barras decorativas: los números de arriba ya dicen lo mismo. El ancho va por CSSOM
                (element.style), que la CSP style-src 'self' permite; no hay atributos style en el HTML. */}
            <dd className="desglose__barras" aria-hidden="true">
              <span className="desglose__barra desglose__barra--jugador" style={{ width: `${(valor / tope) * 100}%` }} />
              <span className="desglose__barra desglose__barra--promedio" style={{ width: `${(referencia / tope) * 100}%` }} />
            </dd>
          </div>
        )
      })}
    </dl>
  )
}

function indice(metrica: string): number {
  const i = METRICAS.indexOf(metrica)
  return i < 0 ? METRICAS.length : i
}
