import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { cargarRecursos, type Recurso, type Recursos } from '../api/dataDragon'
import type { Clave } from '../i18n/es'
import { useIdioma, type Idioma } from '../i18n/idioma'

const ContextoRecursos = createContext<Recursos | null>(null)

type Props = {
  children: ReactNode
  /** Para tests: reemplaza la descarga de Data Dragon. */
  cargar?: (idioma: Idioma) => Promise<Recursos>
}

/**
 * Ítems, hechizos y runas del idioma activo (KAN-48). Se monta solo donde se usan (historial,
 * detalle), así la portada no descarga nada. Sin datos (cargando o falla) se ven marcadores.
 */
export function ProveedorRecursos({ children, cargar = cargarRecursos }: Props) {
  const { idioma } = useIdioma()
  const [estado, setEstado] = useState<{ idioma: Idioma; recursos: Recursos } | null>(null)

  useEffect(() => {
    let vigente = true
    cargar(idioma).then(
      (recursos) => {
        if (vigente) setEstado({ idioma, recursos })
      },
      () => {
        // Data Dragon caído o bloqueado: quedan los marcadores; se reintenta al cambiar de idioma o recargar.
      },
    )
    return () => {
      vigente = false
    }
  }, [idioma, cargar])

  const recursos = estado?.idioma === idioma ? estado.recursos : null
  return <ContextoRecursos.Provider value={recursos}>{children}</ContextoRecursos.Provider>
}

/** Recursos cargados del idioma activo; null mientras cargan o si falló la descarga. */
export const useRecursos = () => useContext(ContextoRecursos)

type Tipo = 'items' | 'hechizos' | 'runas'

const ETIQUETA: Record<Tipo, Clave> = { items: 'recurso.item', hechizos: 'recurso.hechizo', runas: 'recurso.runa' }

/**
 * Ícono de un ítem, hechizo o runa. null = slot vacío (sin texto); un id desconocido o una imagen
 * rota = marcador del mismo tamaño con texto para lectores, así la fila no se desalinea.
 */
export function IconoRecurso({
  tipo,
  id,
  tamano = 22,
  decorativo = false,
}: {
  tipo: Tipo
  id: number | null | undefined
  tamano?: number
  /** El nombre ya está escrito al lado. */
  decorativo?: boolean
}) {
  const { t } = useIdioma()
  const recursos = useContext(ContextoRecursos)
  const recurso: Recurso | undefined = id == null ? undefined : recursos?.[tipo].get(id)
  const [rota, setRota] = useState<string | null>(null)
  const clase = `icono icono--${tamano}`

  if (id == null) return <span className={`${clase} icono--vacio`} aria-hidden="true" />
  if (!recurso || rota === recurso.imagen) {
    if (decorativo) return <span className={`${clase} icono--marcador`} aria-hidden="true" />
    const texto = t(ETIQUETA[tipo]).replace('{id}', String(id))
    return <span className={`${clase} icono--marcador`} role="img" aria-label={texto} title={texto} data-testid="icono-marcador" />
  }
  return (
    <img
      className={clase}
      src={recurso.imagen}
      alt={decorativo ? '' : recurso.nombre}
      title={decorativo ? undefined : recurso.nombre}
      width={tamano}
      height={tamano}
      loading="lazy"
      referrerPolicy="no-referrer"
      onError={() => setRota(recurso.imagen)}
    />
  )
}

/** Ícono con su nombre escrito al lado (KAN-70). Sin catálogo, el nombre es "Runa {id}" o similar. */
export function RecursoConNombre({ tipo, id, tamano = 22 }: { tipo: Tipo; id: number; tamano?: number }) {
  const { t } = useIdioma()
  const nombre = useContext(ContextoRecursos)?.[tipo].get(id)?.nombre ?? t(ETIQUETA[tipo]).replace('{id}', String(id))
  return (
    <span className="recurso">
      <IconoRecurso tipo={tipo} id={id} tamano={tamano} decorativo />
      <span>{nombre}</span>
    </span>
  )
}
