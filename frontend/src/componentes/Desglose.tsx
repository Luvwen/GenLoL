import type { Benchmark, MetricaDesglose } from '../api/partidas'
import type { Clave } from '../i18n/es'
import { useIdioma, type Idioma } from '../i18n/idioma'
import { formatoNumero, formatoPorcentaje } from '../formato'
import { partesRango } from './InsigniaRango'

const METRICAS = ['KDA', 'PARTICIPACION_KILLS', 'PORCENTAJE_DANO', 'ORO_POR_MINUTO', 'CS_POR_MINUTO', 'VISION', 'OBJETIVOS']

/** Texto de un valor; "—" si no es un número finito (nulo, NaN o infinito). */
function formatoMetrica(metrica: string, valor: number, idioma: Idioma): string {
  if (typeof valor !== 'number' || !Number.isFinite(valor)) return '—'
  return formatoMetricaFinita(metrica, valor, idioma)
}

/** Porcentaje de 0 a 100 de `valor` sobre `tope`, siempre un número válido para un estilo (nunca NaN). */
function porcentaje(valor: number, tope: number): string {
  if (typeof valor !== 'number' || !Number.isFinite(valor) || !Number.isFinite(tope) || tope <= 0) return '0%'
  return `${Math.min(100, Math.max(0, (valor / tope) * 100))}%`
}

function formatoMetricaFinita(metrica: string, valor: number, idioma: Idioma): string {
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
  const ordenadas = metricas.toSorted((a, b) => indice(a.metrica) - indice(b.metrica))
  return (
    <dl className="desglose">
      {ordenadas.map(({ metrica, valor, referencia }) => {
        const tope = Math.max(valor, referencia)
        const base = Number.isFinite(tope) && tope > 0 ? tope : 1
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
              <span className="desglose__barra desglose__barra--jugador" style={{ width: porcentaje(valor, base) }} />
              <span className="desglose__barra desglose__barra--promedio" style={{ width: porcentaje(referencia, base) }} />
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

const ROLES = ['TOP', 'JUNGLE', 'MIDDLE', 'BOTTOM', 'UTILITY']

type PropsVsTier = {
  metricas: MetricaDesglose[]
  /** Promedios del tier y Rol del jugador; null o ausente si no hay con qué comparar. */
  benchmark?: Benchmark | null
  rol: string
}

/**
 * Desglose con barras verticales (KAN-87): el valor del jugador junto al promedio de su tier y Rol (o el
 * global del Rol cuando el tier no tiene muestras). Sin promedio se ve solo el jugador. Los textos del
 * servidor nunca se muestran tal cual: el tier y el Rol salen de listas cerradas.
 */
export function DesgloseVsTier({ metricas, benchmark, rol }: PropsVsTier) {
  const { t, idioma } = useIdioma()
  const ordenadas = metricas.toSorted((a, b) => indice(a.metrica) - indice(b.metrica))
  const promedios = new Map((benchmark?.metricas ?? []).map((m) => [m.metrica as string, m]))
  const tier = benchmark ? partesRango(t, benchmark.tier) : null
  const nombreRol = ROLES.includes(rol) ? t(`rol.${rol}` as Clave) : ''
  const usaTier = [...promedios.values()].some((m) => !m.respaldo)
  const usaRespaldo = [...promedios.values()].some((m) => m.respaldo)
  const etiquetaTier = tier ? t('vsTier.promedioTier').replace('{tier}', tier.nombre).replace('{rol}', nombreRol) : ''
  return (
    <div className="vs-tier">
      <ul className="vs-tier__leyenda">
        <li className="vs-tier__leyenda-item">
          <span className="vs-tier__muestra vs-tier__muestra--jugador" aria-hidden="true" />
          {t('vsTier.vos')}
        </li>
        {promedios.size === 0 && <li className="vs-tier__leyenda-item">{t('vsTier.sinPromedio')}</li>}
        {usaTier && tier && (
          <li className="vs-tier__leyenda-item">
            <span className="vs-tier__muestra vs-tier__muestra--promedio" aria-hidden="true" />
            {etiquetaTier}
          </li>
        )}
        {usaRespaldo && (
          <li className="vs-tier__leyenda-item">
            <span className="vs-tier__muestra vs-tier__muestra--respaldo" aria-hidden="true" />
            {t('vsTier.promedioGlobal')}
          </li>
        )}
      </ul>
      <ul className="vs-tier__metricas">
        {ordenadas.map(({ metrica, valor }) => {
          const conocida = METRICAS.includes(metrica)
          const promedio = promedios.get(metrica)
          const valido = promedio !== undefined && Number.isFinite(promedio.promedio) && promedio.promedio > 0
          const referencia = valido ? promedio.promedio : NaN
          const tope = Math.max(...[valor, referencia].filter((n) => typeof n === 'number' && Number.isFinite(n) && n > 0), 0)
          const textoValor = formatoMetrica(metrica, valor, idioma)
          const textoPromedio = valido ? formatoMetrica(metrica, referencia, idioma) : '—'
          const nombre = conocida ? t(`metrica.${metrica}` as Clave) : metrica
          const nombreCorto = conocida ? t(`metrica.corta.${metrica}` as Clave) : metrica
          const aria = (
            !promedio
              ? t('vsTier.ariaSolo')
              : !valido
                ? t('vsTier.ariaSinPromedio')
                : promedio.respaldo || !tier
                  ? t('vsTier.ariaGlobal')
                  : t('vsTier.ariaTier').replace('{tier}', tier.nombre)
          )
            .replace('{metrica}', nombre)
            .replace('{valor}', textoValor === '—' ? t('vsTier.sinDatos') : textoValor)
            .replace('{promedio}', textoPromedio === '—' ? t('vsTier.sinDatos') : textoPromedio)
          return (
            <li key={metrica} className="vs-tier__metrica">
              <div role="img" aria-label={aria} className="vs-tier__grupo">
                <div className="vs-tier__barras">
                  {/* La altura va por CSSOM (element.style), que la CSP style-src 'self' permite. */}
                  <div className="vs-tier__columna">
                    <span className="vs-tier__valor">{textoValor}</span>
                    <span className="vs-tier__pista">
                      <span className="vs-tier__barra vs-tier__barra--jugador" style={{ height: porcentaje(valor, tope) }} />
                    </span>
                  </div>
                  {promedio && (
                    <div className="vs-tier__columna">
                      <span className="vs-tier__valor vs-tier__valor--promedio">{textoPromedio}</span>
                      <span className="vs-tier__pista">
                        <span
                          className={`vs-tier__barra vs-tier__barra--promedio${promedio.respaldo ? ' vs-tier__barra--respaldo' : ''}`}
                          style={{ height: porcentaje(referencia, tope) }}
                          title={promedio.respaldo ? t('vsTier.promedioGlobal') : etiquetaTier || undefined}
                        />
                      </span>
                    </div>
                  )}
                </div>
                <span className="vs-tier__nombre">{nombreCorto}</span>
              </div>
            </li>
          )
        })}
      </ul>
    </div>
  )
}
