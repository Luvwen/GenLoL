import { useCallback, useEffect, useRef, type ReactNode, type RefObject } from 'react'
import { flushSync } from 'react-dom'
import { Link, useLocation } from 'react-router'
import { usePreferenciaBarraLateral } from '../barraLateral'
import { useIdioma } from '../i18n/idioma'
import type { Clave } from '../i18n/es'

export const ID_NAVEGACION_PRINCIPAL = 'navegacion-principal'

type Item = {
  ruta: string
  clave: Clave
  icono: ReactNode
  coincide: (pathname: string) => boolean
}

const propiedadesIcono = {
  viewBox: '0 0 20 20',
  width: 20,
  height: 20,
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 1.6,
  strokeLinecap: 'round',
  strokeLinejoin: 'round',
  'aria-hidden': true,
  focusable: false,
} as const

/** Rutas fijas del menú: sumar una vista es agregar una entrada. */
const ITEMS: readonly Item[] = [
  {
    ruta: '/',
    clave: 'nav.buscar',
    coincide: (p) => p === '/' || p.startsWith('/perfil/'),
    icono: (
      <svg {...propiedadesIcono}>
        <circle cx="9" cy="9" r="5.5" />
        <path d="M13.2 13.2 17 17" />
      </svg>
    ),
  },
  {
    ruta: '/campeones',
    clave: 'nav.campeones',
    coincide: (p) => p === '/campeones' || p.startsWith('/campeones/'),
    icono: (
      <svg {...propiedadesIcono}>
        <path d="M3 3h5.5v5.5H3zM11.5 3H17v5.5h-5.5zM3 11.5h5.5V17H3zM11.5 11.5H17V17h-5.5z" />
      </svg>
    ),
  },
  {
    ruta: '/leaderboard',
    clave: 'nav.leaderboard',
    coincide: (p) => p === '/leaderboard' || p.startsWith('/leaderboard/'),
    icono: (
      <svg {...propiedadesIcono}>
        <path d="M3 17V11h4v6M8 17V3h4v14M13 17V8h4v9" />
      </svg>
    ),
  },
]

type Props = {
  /** Panel abierto (solo importa en pantallas angostas). */
  abierta: boolean
  onCerrar: () => void
  botonMenuRef: RefObject<HTMLButtonElement | null>
}

export function BarraLateral({ abierta, onCerrar, botonMenuRef }: Props) {
  const { t } = useIdioma()
  const { pathname } = useLocation()
  const [colapsada, alternar] = usePreferenciaBarraLateral()
  const navRef = useRef<HTMLElement>(null)

  // Cierra el panel y devuelve el foco a la hamburguesa. flushSync: el contenido deja de ser inerte antes del focus().
  const cerrarYVolver = useCallback(() => {
    flushSync(onCerrar)
    botonMenuRef.current?.focus()
  }, [onCerrar, botonMenuRef])

  // Al abrir el panel, el foco va al primer enlace; Escape lo cierra y devuelve el foco al botón.
  useEffect(() => {
    if (!abierta) return
    navRef.current?.querySelector<HTMLElement>('a')?.focus()
    const alTeclear = (e: KeyboardEvent) => {
      if (e.key === 'Escape') cerrarYVolver()
    }
    document.addEventListener('keydown', alTeclear)
    return () => document.removeEventListener('keydown', alTeclear)
  }, [abierta, cerrarYVolver])

  const clases = ['barra-lateral', colapsada && 'barra-lateral--colapsada', abierta && 'barra-lateral--abierta']
    .filter(Boolean)
    .join(' ')

  return (
    <>
      <div className="barra-lateral__telon" aria-hidden="true" hidden={!abierta} onClick={onCerrar} />
      <aside className={clases}>
        <button type="button" className="barra-lateral__cerrar" aria-label={t('nav.cerrar')} onClick={cerrarYVolver}>
          <svg {...propiedadesIcono}>
            <path d="M5 5l10 10M15 5 5 15" />
          </svg>
        </button>
        <nav id={ID_NAVEGACION_PRINCIPAL} className="barra-lateral__nav" ref={navRef} aria-label={t('nav.principal')}>
          <ul className="barra-lateral__lista">
            {ITEMS.map((item) => {
              const activo = item.coincide(pathname)
              const texto = t(item.clave)
              return (
                <li key={item.ruta}>
                  <Link
                    to={item.ruta}
                    className={`barra-lateral__item${activo ? ' barra-lateral__item--activo' : ''}`}
                    aria-current={activo ? 'page' : undefined}
                    title={colapsada ? texto : undefined}
                    onClick={onCerrar}
                  >
                    {item.icono}
                    <span className="barra-lateral__texto">{texto}</span>
                  </Link>
                </li>
              )
            })}
          </ul>
        </nav>
        <button
          type="button"
          className="barra-lateral__alternar"
          aria-expanded={!colapsada}
          aria-controls={ID_NAVEGACION_PRINCIPAL}
          aria-label={colapsada ? t('nav.expandir') : t('nav.contraer')}
          title={colapsada ? t('nav.expandir') : t('nav.contraer')}
          onClick={alternar}
        >
          <svg {...propiedadesIcono}>
            <path d={colapsada ? 'M8 4l6 6-6 6' : 'M12 4l-6 6 6 6'} />
          </svg>
        </button>
      </aside>
    </>
  )
}
