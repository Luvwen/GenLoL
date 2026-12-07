import { COLAS_HISTORIAL, type ColaHistorial, type FiltrosHistorial as Filtros } from '../api/perfiles'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { ROLES } from '../roles'
import { useCatalogoCampeones } from './Campeon'
import { Pestanas } from './Pestanas'

const PESTANAS: (ColaHistorial | undefined)[] = [undefined, ...COLAS_HISTORIAL]

export const idPestana = (cola: ColaHistorial | undefined) => `historial-cola-${cola ?? 'todas'}`
export const ID_PANEL = 'historial-panel'

/**
 * Pestañas de cola y filtros de campeón y rol (KAN-48). Listas cerradas: el valor elegido siempre es
 * uno de los ofrecidos.
 */
export function FiltrosHistorial({
  filtros,
  onCambio,
  campeonesVistos,
}: {
  filtros: Filtros
  onCambio: (filtros: Filtros) => void
  /** Campeones de las Partidas cargadas: opciones de respaldo si Data Dragon no está disponible. */
  campeonesVistos: readonly number[]
}) {
  const { t, idioma } = useIdioma()
  const catalogo = useCatalogoCampeones()
  const activa = PESTANAS.indexOf(filtros.cola)

  // Con catálogo: todos los campeones por nombre. Sin él: los vistos, con el texto de respaldo.
  // El elegido siempre tiene su opción (aunque no esté en el catálogo): el select nunca miente.
  const respaldo = (id: number): [number, string] => [id, t('partida.campeon').replace('{id}', String(id))]
  const opciones: [number, string][] = catalogo
    ? [
        ...[...catalogo].map(([id, c]): [number, string] => [id, c.nombre]).sort((a, b) => a[1].localeCompare(b[1], idioma)),
        ...(filtros.campeon !== undefined && !catalogo.has(filtros.campeon) ? [respaldo(filtros.campeon)] : []),
      ]
    : [...new Set([...campeonesVistos, ...(filtros.campeon !== undefined ? [filtros.campeon] : [])])].sort((a, b) => a - b).map(respaldo)

  return (
    <div className="filtros-historial">
      <Pestanas
        etiqueta={t('filtros.colas')}
        pestanas={PESTANAS.map((cola) => ({
          id: idPestana(cola),
          texto: t(cola === undefined ? 'filtros.todas' : (`filtros.cola.${cola}` as Clave)),
        }))}
        activa={activa}
        onCambio={(i) => onCambio({ ...filtros, cola: PESTANAS[i] })}
        idPanel={ID_PANEL}
      />

      <div className="filtros-historial__selectores">
        <label className="selector">
          <span className="selector__etiqueta">{t('filtros.campeon')}</span>
          <select
            className="selector__control"
            value={filtros.campeon ?? ''}
            onChange={(e) => onCambio({ ...filtros, campeon: e.target.value === '' ? undefined : Number(e.target.value) })}
          >
            <option value="">{t('filtros.todos')}</option>
            {opciones.map(([id, nombre]) => (
              <option key={id} value={id}>
                {nombre}
              </option>
            ))}
          </select>
        </label>
        <label className="selector">
          <span className="selector__etiqueta">{t('filtros.rol')}</span>
          <select
            className="selector__control"
            value={filtros.rol ?? ''}
            onChange={(e) => onCambio({ ...filtros, rol: e.target.value === '' ? undefined : e.target.value })}
          >
            <option value="">{t('filtros.todos')}</option>
            {[...ROLES].map((rol) => (
              <option key={rol} value={rol}>
                {t(`rol.${rol}` as Clave)}
              </option>
            ))}
          </select>
        </label>
      </div>
    </div>
  )
}
