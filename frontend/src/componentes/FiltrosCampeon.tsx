import { useId } from 'react'
import type { FiltrosCampeon as Filtros, Tier } from '../api/campeones'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { esRegion, REGIONES } from '../regiones'
import { ROLES } from '../roles'
import { IconoRol } from './IconoRol'
import { partesRango, TIERS_RIOT } from './InsigniaRango'

type Props = {
  /** Posición marcada (la de la URL o la que aplicó la API); null, ninguna. */
  rol: string | null
  tier?: Tier
  region?: Filtros['region']
  onCambio: (clave: 'rol' | 'tier' | 'region', valor: string | undefined) => void
}

const esTier = (valor: string): valor is Tier => (TIERS_RIOT as readonly string[]).includes(valor)

/** Filtros de las estadísticas del campeón (KAN-110): posición, rango y servidor. */
export function FiltrosCampeon({ rol, tier, region, onCambio }: Props) {
  const { t } = useIdioma()
  const id = useId()
  return (
    <div className="filtros-campeon" role="group" aria-label={t('campeon.filtros')}>
      <fieldset className="filtros-campeon__posicion">
        <legend className="solo-lector">{t('campeon.posicion')}</legend>
        <div className="filtros-campeon__roles">
          {[...ROLES].map((r) => (
            <label key={r} className="filtros-campeon__rol" title={t(`rol.${r}` as Clave)}>
              <input
                type="radio"
                className="segmentado__entrada"
                name={`${id}-rol`}
                value={r}
                checked={rol === r}
                onChange={() => onCambio('rol', r)}
              />
              <IconoRol rol={r} />
            </label>
          ))}
        </div>
      </fieldset>

      <div className="campo">
        <label className="solo-lector" htmlFor={`${id}-tier`}>
          {t('campeon.rango')}
        </label>
        <select
          id={`${id}-tier`}
          className="campo__entrada"
          value={tier ?? ''}
          onChange={(e) => onCambio('tier', esTier(e.target.value) ? e.target.value : undefined)}
        >
          <option value="">{t('campeon.todosRangos')}</option>
          {TIERS_RIOT.map((valor) => (
            <option key={valor} value={valor}>
              {partesRango(t, valor)?.nombre}
            </option>
          ))}
        </select>
      </div>

      <div className="campo">
        <label className="solo-lector" htmlFor={`${id}-region`}>
          {t('campeon.servidor')}
        </label>
        <select
          id={`${id}-region`}
          className="campo__entrada"
          value={region ?? ''}
          onChange={(e) => onCambio('region', esRegion(e.target.value) ? e.target.value : undefined)}
        >
          <option value="">{t('campeon.todosServidores')}</option>
          {REGIONES.map(({ codigo }) => (
            <option key={codigo} value={codigo}>
              {t(`region.${codigo}`)}
            </option>
          ))}
        </select>
      </div>
    </div>
  )
}
