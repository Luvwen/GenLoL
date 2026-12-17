import type { ReactNode } from 'react'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { ROLES } from '../roles'

/** Resalta la línea del mapa que juega cada Rol (dibujo propio, sin recursos externos). */
const TRAZOS: Record<string, ReactNode> = {
  TOP: <path d="M2.5 13.5V2.5h11" />,
  JUNGLE: <path d="M3 3.5l4.5 0-4.5 4.5zM13 12.5l-4.5 0 4.5-4.5z" fill="currentColor" />,
  MIDDLE: <path d="M3.5 12.5l9-9" />,
  BOTTOM: <path d="M2.5 13.5h11v-11" />,
  UTILITY: <path d="M8 4.5v7M4.5 8h7" />,
}

/** Ícono de un Rol de Riot; el nombre localizado es su texto accesible. Un código fuera de la lista cerrada no se dibuja. */
export function IconoRol({ rol }: { rol: string }) {
  const { t } = useIdioma()
  if (!ROLES.has(rol)) return null
  const nombre = t(`rol.${rol}` as Clave)
  return (
    <svg className="icono-rol" viewBox="0 0 16 16" width={24} height={24} role="img" aria-label={nombre}>
      <title>{nombre}</title>
      <rect className="icono-rol__mapa" x="1.5" y="1.5" width="13" height="13" rx="2" />
      <path className="icono-rol__mapa" d="M3.5 12.5l9-9" />
      <g className="icono-rol__trazo">{TRAZOS[rol]}</g>
    </svg>
  )
}
