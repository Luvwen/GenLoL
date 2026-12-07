import type { PartidaResumen } from '../api/perfiles'
import { formatoNota, formatoNumero, formatoPorcentaje } from '../formato'
import { resumir, tramoWinrate } from '../historial'
import { useIdioma } from '../i18n/idioma'

/**
 * Resumen arriba del listado (KAN-48), sobre las Partidas cargadas: crece con el scroll (20, 40, 60…).
 * Las victorias y derrotas llevan el color del tramo de % de victorias; el % va también como texto.
 */
export function ResumenHistorial({ partidas }: { partidas: readonly PartidaResumen[] }) {
  const { t, idioma } = useIdioma()
  const r = resumir(partidas)
  const tramo = r.winrate === null ? 'neutro' : tramoWinrate(r.winrate)
  const n = partidas.length
  return (
    <section className="resumen-historial" aria-labelledby="resumen-historial-titulo">
      <h3 id="resumen-historial-titulo" className="resumen-historial__titulo">
        {t(n === 1 ? 'resumen.tituloUna' : 'resumen.titulo').replace('{n}', String(n))}
      </h3>
      <dl className="resumen-historial__datos">
        <div className="resumen-historial__dato">
          <dt>{t('resumen.vd')}</dt>
          <dd className={`resumen-historial__vd tramo tramo--${tramo}`}>
            {t('resumen.vdValor').replace('{v}', String(r.victorias)).replace('{d}', String(r.derrotas))}
          </dd>
        </div>
        <div className="resumen-historial__dato">
          <dt>{t('resumen.winrate')}</dt>
          <dd>{r.winrate === null ? '–' : formatoPorcentaje(r.winrate / 100, idioma)}</dd>
        </div>
        <div className="resumen-historial__dato">
          <dt>{t('resumen.nota')}</dt>
          <dd>{r.notaPromedio === null ? '–' : formatoNota(r.notaPromedio, idioma)}</dd>
        </div>
        <div className="resumen-historial__dato">
          <dt>{t('resumen.puesto')}</dt>
          <dd>{r.puestoPromedio === null ? '–' : formatoNumero(r.puestoPromedio, idioma, 1)}</dd>
        </div>
      </dl>
    </section>
  )
}
