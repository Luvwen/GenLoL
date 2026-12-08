import { COLAS_HISTORIAL, type ColaHistorial, type FiltrosHistorial as Filtros } from '../api/perfiles'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { ROLES } from '../roles'
import type { OpcionCampeon } from '../busquedaCampeon'
import { useCatalogoCampeones } from './Campeon'
import { ComboCampeon } from './ComboCampeon'
import { Pestanas } from './Pestanas'

const PESTANAS: (ColaHistorial | undefined)[] = [undefined, ...COLAS_HISTORIAL]

export const idPestana = (cola: ColaHistorial | undefined) => `historial-cola-${cola ?? 'todas'}`
export const ID_PANEL = 'historial-panel'

/**
 * Pestañas de cola y filtros de campeón (buscable, KAN-58) y rol (KAN-48). Listas cerradas: el valor
 * elegido siempre es uno de los ofrecidos.
 */
export function FiltrosHistorial({
  filtros,
  onCambio,
  campeonesVistos,
  masJugados,
}: {
  filtros: Filtros
  onCambio: (filtros: Filtros) => void
  /** Campeones de las Partidas cargadas: opciones de respaldo si Data Dragon no está disponible. */
  campeonesVistos: readonly number[]
  /** Más jugados de la cola activa (de /resumen), de más a menos; van arriba en el filtro de campeón. */
  masJugados: readonly number[]
}) {
  const { t } = useIdioma()
  const catalogo = useCatalogoCampeones()
  const activa = PESTANAS.indexOf(filtros.cola)

  // Con catálogo: todos los campeones. Sin él: los vistos, con el texto de respaldo. El elegido
  // siempre tiene su opción (aunque no esté en el catálogo): el filtro nunca miente.
  const respaldo = (id: number): OpcionCampeon => ({ id, nombre: t('partida.campeon').replace('{id}', String(id)) })
  const elegido = filtros.campeon !== undefined ? [filtros.campeon] : []
  const opciones: OpcionCampeon[] = catalogo
    ? [
        ...[...catalogo].map(([id, c]) => ({ id, nombre: c.nombre })),
        ...elegido.filter((id) => !catalogo.has(id)).map(respaldo),
      ]
    : [...new Set([...campeonesVistos, ...elegido])].map(respaldo)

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
        <ComboCampeon
          valor={filtros.campeon}
          opciones={opciones}
          masJugados={masJugados}
          onCambio={(campeon) => onCambio({ ...filtros, campeon })}
        />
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
