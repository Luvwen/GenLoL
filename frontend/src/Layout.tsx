import { useCallback, useRef, useState } from 'react'
import { Link, ScrollRestoration, useLocation } from 'react-router'
import { BarraLateral, ID_NAVEGACION_PRINCIPAL } from './componentes/BarraLateral'
import { EstadoApi } from './componentes/EstadoApi'
import { SalidaConCarga } from './componentes/SalidaConCarga'
import { SelectorIdioma } from './componentes/SelectorIdioma'
import { useIdioma } from './i18n/idioma'

export function Layout({ retryDelaysMs }: { retryDelaysMs?: readonly number[] }) {
  const { t } = useIdioma()
  const { pathname } = useLocation()
  const [menuAbierto, setMenuAbierto] = useState(false)
  const [rutaAnterior, setRutaAnterior] = useState(pathname)
  const botonMenuRef = useRef<HTMLButtonElement>(null)
  const cerrarMenu = useCallback(() => setMenuAbierto(false), [])

  // Al navegar (también con atrás/adelante) el panel de pantallas angostas se cierra.
  if (rutaAnterior !== pathname) {
    setRutaAnterior(pathname)
    setMenuAbierto(false)
  }

  return (
    <div className="layout">
      <BarraLateral abierta={menuAbierto} onCerrar={cerrarMenu} botonMenuRef={botonMenuRef} />
      <div className="layout__principal" inert={menuAbierto || undefined}>
        <header className="cabecera">
          <div className="contenedor cabecera__fila">
            <div className="cabecera__grupo">
              <button
                ref={botonMenuRef}
                type="button"
                className="cabecera__menu"
                aria-expanded={menuAbierto}
                aria-controls={ID_NAVEGACION_PRINCIPAL}
                aria-label={t('nav.abrir')}
                onClick={() => setMenuAbierto((abierto) => !abierto)}
              >
                <svg viewBox="0 0 20 20" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" aria-hidden="true" focusable="false">
                  <path d="M3 5h14M3 10h14M3 15h14" />
                </svg>
              </button>
              <Link to="/" className="cabecera__marca">
                {t('app.nombre')}
              </Link>
            </div>
            <SelectorIdioma />
          </div>
        </header>
        <main className="contenedor contenido">
          <SalidaConCarga />
        </main>
        {/* Al volver del detalle, el historial queda en la misma posición. */}
        <ScrollRestoration />
        <footer className="pie">
          <div className="contenedor pie__fila">
            <div className="pie__legal">
              <p className="pie__riot">{t('pie.riot')}</p>
              <nav className="pie__enlaces" aria-label={t('pie.legal')}>
                <Link to="/privacidad">{t('pie.privacidad')}</Link>
                <Link to="/terminos">{t('pie.terminos')}</Link>
              </nav>
            </div>
            <EstadoApi retryDelaysMs={retryDelaysMs} />
          </div>
        </footer>
      </div>
    </div>
  )
}
