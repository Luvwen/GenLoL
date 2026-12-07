import { useRef, type KeyboardEvent } from 'react'
import { COLAS_HISTORIAL, type ColaHistorial, type FiltrosHistorial as Filtros } from '../api/perfiles'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { ROLES } from '../roles'
import { useCatalogoCampeones } from './Campeon'

const PESTANAS: (ColaHistorial | undefined)[] = [undefined, ...COLAS_HISTORIAL]

export const idPestana = (cola: ColaHistorial | undefined) => `historial-cola-${cola ?? 'todas'}`
export const ID_PANEL = 'historial-panel'

/**
 * Pestañas de cola y filtros de campeón y rol (KAN-48). Listas cerradas: el valor elegido siempre es
 * uno de los ofrecidos. Las pestañas siguen el patrón ARIA tablist (flechas, Inicio y Fin).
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
  const pestanas = useRef<(HTMLButtonElement | null)[]>([])
  const activa = PESTANAS.indexOf(filtros.cola)

  const elegirCola = (indice: number) => {
    onCambio({ ...filtros, cola: PESTANAS[indice] })
    pestanas.current[indice]?.focus()
  }

  // Se parte de la pestaña que recibió la tecla (no de la activa del último render): dos flechas
  // seguidas, antes de que la URL se actualice, avanzan dos pestañas.
  const alTeclear = (e: KeyboardEvent<HTMLButtonElement>, desde: number) => {
    const ultimo = PESTANAS.length - 1
    const destino =
      e.key === 'ArrowRight' ? (desde + 1) % PESTANAS.length
      : e.key === 'ArrowLeft' ? (desde - 1 + PESTANAS.length) % PESTANAS.length
      : e.key === 'Home' ? 0
      : e.key === 'End' ? ultimo
      : null
    if (destino === null) return
    e.preventDefault()
    elegirCola(destino)
  }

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
      <div className="pestanas" role="tablist" aria-label={t('filtros.colas')}>
        {PESTANAS.map((cola, i) => (
          <button
            key={cola ?? 'todas'}
            ref={(el) => {
              pestanas.current[i] = el
            }}
            id={idPestana(cola)}
            type="button"
            role="tab"
            aria-selected={i === activa}
            aria-controls={ID_PANEL}
            tabIndex={i === activa ? 0 : -1}
            className="pestanas__pestana"
            onClick={() => elegirCola(i)}
            onKeyDown={(e) => alTeclear(e, i)}
          >
            {t(cola === undefined ? 'filtros.todas' : (`filtros.cola.${cola}` as Clave))}
          </button>
        ))}
      </div>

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
