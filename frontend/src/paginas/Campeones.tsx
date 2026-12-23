import { useMemo } from 'react'
import { useCatalogoCampeones, useEstadoCatalogo } from '../componentes/Campeon'
import { CeldaCampeon } from '../componentes/CeldaCampeon'
import { Cargando, ErrorEstado } from '../componentes/Estados'
import { Pestanas } from '../componentes/Pestanas'
import { useIdioma } from '../i18n/idioma'

const ID_PANEL = 'campeones-panel'
const ID_PESTANA = 'campeones-pestana-campeones'

/** Todos los campeones (KAN-109), ordenados por nombre en el idioma activo. */
export function Campeones() {
  const { t, idioma } = useIdioma()
  const catalogo = useCatalogoCampeones()
  const { estado, reintentar } = useEstadoCatalogo()
  const ids = useMemo(
    () => [...(catalogo ?? [])].sort(([, a], [, b]) => a.nombre.localeCompare(b.nombre, idioma)).map(([id]) => id),
    [catalogo, idioma],
  )

  return (
    <div className="campeones">
      <h1>{t('nav.campeones')}</h1>
      <p className="campeones__descripcion">{t('grillaCampeones.subtitulo')}</p>
      <Pestanas
        etiqueta={t('grillaCampeones.vistas')}
        pestanas={[
          { id: ID_PESTANA, texto: t('nav.campeones') },
          {
            id: 'campeones-pestana-leaderboard',
            texto: t('nav.leaderboard'),
            deshabilitada: true,
            nota: t('grillaCampeones.proximamente'),
          },
        ]}
        activa={0}
        // Una sola vista habilitada: no hay nada que cambiar.
        onCambio={() => {}}
        idPanel={ID_PANEL}
      />
      <div id={ID_PANEL} role="tabpanel" aria-labelledby={ID_PESTANA}>
        {estado === 'cargando' && <Cargando />}
        {estado === 'error' && <ErrorEstado onReintentar={reintentar} />}
        {estado === 'listo' && (
          <ul className="grilla-campeones">
            {ids.map((id) => (
              <li key={id}>
                <CeldaCampeon id={id} />
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  )
}
