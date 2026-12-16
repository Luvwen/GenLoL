import type { PartidaResumen } from '../api/perfiles'
import { formatoNota, formatoNumero, formatoPorcentaje } from '../formato'
import { resumir } from '../historial'
import { useIdioma } from '../i18n/idioma'
import { claseNivel, nivelDeNota, nivelDePuesto, nivelDeWinrate } from '../niveles'

/**
 * Resumen arriba del listado (KAN-48), sobre las Partidas cargadas: crece con el scroll (20, 40, 60…).
 * V y D llevan colores fijos de los extremos de la escala (KAN-85: --nivel-8 y --nivel-1); el % de
 * victorias, el color de su nivel; Nota y Puesto promedio, el suyo (KAN-55, KAN-58). El número siempre va como texto.
 */
export function ResumenHistorial({ partidas }: { partidas: readonly PartidaResumen[] }) {
  const { t, idioma } = useIdioma()
  const r = resumir(partidas)
  const n = partidas.length
  return (
    <section className="resumen-historial" aria-labelledby="resumen-historial-titulo">
      <h3 id="resumen-historial-titulo" className="resumen-historial__titulo">
        {t(n === 1 ? 'resumen.tituloUna' : 'resumen.titulo').replace('{n}', String(n))}
      </h3>
      <dl className="resumen-historial__datos">
        <div className="resumen-historial__dato">
          <dt>{t('resumen.vd')}</dt>
          <dd className="resumen-historial__vd">
            <span className="nivel-8">{t('resumen.victorias').replace('{v}', String(r.victorias))}</span>
            <span className="resumen-historial__separador"> · </span>
            <span className="nivel-1">{t('resumen.derrotas').replace('{d}', String(r.derrotas))}</span>
          </dd>
        </div>
        <div className="resumen-historial__dato">
          <dt>{t('resumen.winrate')}</dt>
          <dd className={claseNivel(nivelDeWinrate(r.winrate))}>{r.winrate === null ? '–' : formatoPorcentaje(r.winrate / 100, idioma)}</dd>
        </div>
        <div className="resumen-historial__dato">
          <dt>{t('resumen.nota')}</dt>
          <dd className={claseNivel(nivelDeNota(r.notaPromedio))}>{r.notaPromedio === null ? '–' : formatoNota(r.notaPromedio, idioma)}</dd>
        </div>
        <div className="resumen-historial__dato">
          <dt>{t('resumen.puesto')}</dt>
          <dd className={claseNivel(nivelDePuesto(r.puestoPromedio))}>
            {r.puestoPromedio === null ? '–' : formatoNumero(r.puestoPromedio, idioma, 1)}
          </dd>
        </div>
      </dl>
    </section>
  )
}
