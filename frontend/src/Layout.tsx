import { Link, ScrollRestoration } from 'react-router'
import { EstadoApi } from './componentes/EstadoApi'
import { SalidaConCarga } from './componentes/SalidaConCarga'
import { SelectorIdioma } from './componentes/SelectorIdioma'
import { useIdioma } from './i18n/idioma'

export function Layout({ retryDelaysMs }: { retryDelaysMs?: readonly number[] }) {
  const { t } = useIdioma()
  return (
    <div className="layout">
      <header className="cabecera">
        <div className="contenedor cabecera__fila">
          <Link to="/" className="cabecera__marca">
            {t('app.nombre')}
          </Link>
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
  )
}
