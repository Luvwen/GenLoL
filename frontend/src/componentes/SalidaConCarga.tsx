import { Outlet, useLocation, useNavigation } from 'react-router'
import { Cargando } from './Estados'

/**
 * Outlet de las páginas (KAN-62). Ir a otra ruta espera a su loader: mientras tanto se ve la carga en
 * lugar de la pantalla anterior, como cuando cada página pedía sus datos al montarse. Cambiar solo la
 * query (filtros, pestañas) no pasa por acá: esas navegaciones no esperan a ningún loader.
 */
export function SalidaConCarga() {
  const navegacion = useNavigation()
  const { pathname } = useLocation()
  if (navegacion.state === 'loading' && navegacion.location.pathname !== pathname) return <Cargando />
  return <Outlet />
}
