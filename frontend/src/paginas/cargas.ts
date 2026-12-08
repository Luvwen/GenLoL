import type { ShouldRevalidateFunction } from 'react-router'

/**
 * Las páginas con loader guardan su estado de vista (filtros, pestaña, jugador elegido) en la query.
 * Cambiar solo la query no vuelve a pedir los datos de la página: sería un GET repetido por cada
 * clic. Cambiar la ruta o revalidar a mano (Actualizar, Reintentar) sí. Un enlace a la misma URL
 * exacta vuelve a pedir, como recargar la página (el comportamiento por defecto del router).
 */
export const soloSiCambiaLaRuta: ShouldRevalidateFunction = ({ currentUrl, nextUrl, defaultShouldRevalidate }) =>
  currentUrl.pathname === nextUrl.pathname && currentUrl.search !== nextUrl.search ? false : defaultShouldRevalidate
