import { useId } from 'react'
import { COLAS_LEADERBOARD, REGIONES_LEADERBOARD, type ColaLeaderboard, type RegionLeaderboard } from '../api/leaderboard'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { ROLES } from '../roles'
import type { OpcionCampeon } from '../busquedaCampeon'
import { useCatalogoCampeones } from './Campeon'
import { ComboCampeon } from './ComboCampeon'

type Props = {
  cola: ColaLeaderboard
  region: RegionLeaderboard | 'todas'
  onCola: (cola: ColaLeaderboard) => void
  onRegion: (region: RegionLeaderboard | 'todas') => void
  /** Rol elegido (ya validado); undefined = todos. */
  rol?: string
  onRol: (rol: string | undefined) => void
  /** Campeón elegido (ya validado contra el catálogo); undefined = todos. */
  campeon?: number
  onCampeon: (campeon: number | undefined) => void
}

const esRegionLeaderboard = (valor: string): valor is RegionLeaderboard =>
  (REGIONES_LEADERBOARD as readonly string[]).includes(valor)

/** Filtros del leaderboard: cola y región activos; rol (lista cerrada) y campeón (buscable, KAN-58) filtran por los datos de partidas analizadas (KAN-102). */
export function FiltrosLeaderboard({ cola, region, onCola, onRegion, rol, onRol, campeon, onCampeon }: Props) {
  const { t } = useIdioma()
  const catalogo = useCatalogoCampeones()
  const id = useId()
  const nombre = `${id}-cola`
  // Solo campeones del catálogo; si el elegido no estuviera (no debería: Leaderboard lo valida), igual tiene su opción.
  const opciones: OpcionCampeon[] = catalogo ? [...catalogo].map(([cid, c]) => ({ id: cid, nombre: c.nombre })) : []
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

      <div className="campo">
        <label className="campo__etiqueta" htmlFor={`${id}-rol`}>
          {t('leaderboard.rol')}
        </label>
        <select
          id={`${id}-rol`}
          className="campo__entrada"
          value={rol ?? ''}
          onChange={(e) => onRol(ROLES.has(e.target.value) ? e.target.value : undefined)}
        >
          <option value="">{t('filtros.todos')}</option>
          {[...ROLES].map((r) => (
            <option key={r} value={r}>
              {t(`rol.${r}` as Clave)}
            </option>
          ))}
        </select>
      </div>

      <div className="filtros-leaderboard__campeon">
        <ComboCampeon valor={campeon} opciones={opciones} masJugados={[]} onCambio={onCampeon} />
      </div>
    </div>
  )
}
