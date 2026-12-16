import { useId } from 'react'
import { COLAS_LEADERBOARD, REGIONES_LEADERBOARD, type ColaLeaderboard, type RegionLeaderboard } from '../api/leaderboard'
import { useIdioma } from '../i18n/idioma'

type Props = {
  cola: ColaLeaderboard
  region: RegionLeaderboard | 'todas'
  onCola: (cola: ColaLeaderboard) => void
  onRegion: (region: RegionLeaderboard | 'todas') => void
}

const esRegionLeaderboard = (valor: string): valor is RegionLeaderboard =>
  (REGIONES_LEADERBOARD as readonly string[]).includes(valor)

/** Filtros del leaderboard: cola y región activos; rol y campeón visibles pero deshabilitados hasta que haya datos. */
export function FiltrosLeaderboard({ cola, region, onCola, onRegion }: Props) {
  const { t } = useIdioma()
  const id = useId()
  const nombre = `${id}-cola`
  return (
    <div className="filtros-leaderboard" role="group" aria-label={t('leaderboard.filtros')}>
      <fieldset className="filtros-leaderboard__cola">
        <legend className="campo__etiqueta">{t('leaderboard.cola')}</legend>
        <div className="segmentado">
          {COLAS_LEADERBOARD.map((c) => (
            <label key={c} className="segmentado__opcion">
              <input
                type="radio"
                className="segmentado__entrada"
                name={nombre}
                value={c}
                checked={cola === c}
                onChange={() => onCola(c)}
              />
              <span className="segmentado__texto">{t(c === 'solo' ? 'cola.soloDuo' : 'cola.flex')}</span>
            </label>
          ))}
        </div>
      </fieldset>

      <div className="campo">
        <label className="campo__etiqueta" htmlFor={`${id}-region`}>
          {t('leaderboard.region')}
        </label>
        <select
          id={`${id}-region`}
          className="campo__entrada"
          value={region}
          onChange={(e) => {
            const valor = e.target.value
            if (valor === 'todas') onRegion('todas')
            else if (esRegionLeaderboard(valor)) onRegion(valor)
          }}
        >
          <option value="todas">{t('leaderboard.region.todas')}</option>
          {REGIONES_LEADERBOARD.map((r) => (
            <option key={r} value={r}>
              {t(`region.${r}`)}
            </option>
          ))}
        </select>
      </div>

      {(['rol', 'campeon'] as const).map((filtro) => (
        <div key={filtro} className="campo">
          <label className="campo__etiqueta" htmlFor={`${id}-${filtro}`}>
            {t(`leaderboard.${filtro}`)}
          </label>
          <select id={`${id}-${filtro}`} className="campo__entrada" disabled aria-disabled="true" value="">
            <option value="">{t('leaderboard.proximamente')}</option>
          </select>
        </div>
      ))}
    </div>
  )
}
