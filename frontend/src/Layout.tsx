import { Link, Outlet, ScrollRestoration } from 'react-router'
import { EstadoApi } from './componentes/EstadoApi'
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
        <Outlet />
      </main>
      {/* Al volver del detalle, el historial queda en la misma posición. */}
      <ScrollRestoration />
      <footer className="pie">
        <div className="contenedor pie__fila">
          <p className="pie__riot">{t('pie.riot')}</p>
          <EstadoApi retryDelaysMs={retryDelaysMs} />
        </div>
      </footer>
    </div>
  )
}
