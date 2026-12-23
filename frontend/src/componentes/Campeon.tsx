import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { cargarCatalogo, type Catalogo } from '../api/dataDragon'
import { useIdioma, type Idioma } from '../i18n/idioma'

const ContextoCatalogo = createContext<Catalogo | null>(null)

export type EstadoCatalogo = { estado: 'cargando' | 'error' | 'listo'; reintentar: () => void }

const ContextoEstado = createContext<EstadoCatalogo>({ estado: 'cargando', reintentar: () => {} })

type Props = {
  children: ReactNode
  /** Para tests: reemplaza la descarga de Data Dragon. */
  cargar?: (idioma: Idioma) => Promise<Catalogo>
}

/** Carga el catálogo de campeones del idioma activo. Sin él (cargando o falla), se ve "Campeón {id}". */
export function ProveedorCampeones({ children, cargar = cargarCatalogo }: Props) {
  const { idioma } = useIdioma()
  // catalogo null: la carga de ese idioma falló.
  const [resultado, setResultado] = useState<{ idioma: Idioma; catalogo: Catalogo | null } | null>(null)
  const [intento, setIntento] = useState(0)

  // Un error no se arrastra a otro idioma: al volver, se ve la carga y no el fallo anterior.
  if (resultado && resultado.idioma !== idioma && !resultado.catalogo) setResultado(null)

  useEffect(() => {
    let vigente = true
    cargar(idioma).then(
      (catalogo) => {
        if (vigente) setResultado({ idioma, catalogo })
      },
      () => {
        // Data Dragon caído o bloqueado: queda el texto de respaldo; se reintenta al pedirlo, al cambiar de idioma o al recargar.
        if (vigente) setResultado({ idioma, catalogo: null })
      },
    )
    return () => {
      vigente = false
    }
  }, [idioma, cargar, intento])

  const reintentar = useCallback(() => {
    setResultado(null)
    setIntento((n) => n + 1)
  }, [])

  // Solo el catálogo del idioma activo: mientras llega (o si falla) queda el texto de respaldo.
  const vigente = resultado?.idioma === idioma ? resultado : null
  const catalogo = vigente?.catalogo ?? null
  const estado = !vigente ? 'cargando' : catalogo ? 'listo' : 'error'
  const valor = useMemo<EstadoCatalogo>(() => ({ estado, reintentar }), [estado, reintentar])
  return (
    <ContextoEstado.Provider value={valor}>
      <ContextoCatalogo.Provider value={catalogo}>{children}</ContextoCatalogo.Provider>
    </ContextoEstado.Provider>
  )
}

/** Nombre del campeón con su imagen; "Campeón {id}" si no está en el catálogo. */
export function Campeon({ id }: { id: number }) {
  const { t } = useIdioma()
  const campeon = useContext(ContextoCatalogo)?.get(id)
  const [imagenRota, setImagenRota] = useState<string | null>(null)

  if (!campeon)
    return (
      <span className="campeon">
        <span className="campeon__nombre">{t('partida.campeon').replace('{id}', String(id))}</span>
      </span>
    )
  return (
    <span className="campeon">
      {imagenRota === campeon.imagen ? (
        // Imagen rota: un marcador del mismo tamaño mantiene la alineación.
        <span className="campeon__imagen" aria-hidden="true" data-testid="campeon-marcador" />
      ) : (
        // Decorativa: el nombre va al lado como texto.
        <img
          className="campeon__imagen"
          src={campeon.imagen}
          alt=""
          width={24}
          height={24}
          loading="lazy"
          referrerPolicy="no-referrer"
          onError={() => setImagenRota(campeon.imagen)}
        />
      )}
      {/* En su propio span: donde no entra, se corta con "…" (KAN-59). */}
      <span className="campeon__nombre">{campeon.nombre}</span>
    </span>
  )
}

/** Catálogo de campeones del idioma activo; null mientras carga o si Data Dragon falla. */
export function useCatalogoCampeones(): Catalogo | null {
  return useContext(ContextoCatalogo)
}

/** Estado de la carga del catálogo y cómo volver a pedirlo tras un fallo (KAN-109). */
export function useEstadoCatalogo(): EstadoCatalogo {
  return useContext(ContextoEstado)
}

/**
 * Solo la imagen del campeón (KAN-48), para retratos y miniaturas. El texto alternativo es el nombre,
 * más un detalle opcional (p. ej. "Ahri, Jugador#LAS"); sin catálogo o con la imagen rota, un marcador
 * con ese mismo texto y del mismo tamaño.
 */
export function RetratoCampeon({ id, tamano, detalle }: { id: number; tamano: number; detalle?: string }) {
  const { t } = useIdioma()
  const campeon = useContext(ContextoCatalogo)?.get(id)
  const [imagenRota, setImagenRota] = useState<string | null>(null)
  const nombre = campeon?.nombre ?? t('partida.campeon').replace('{id}', String(id))
  const texto = detalle ? `${nombre}, ${detalle}` : nombre
  const clases = `retrato retrato--${tamano}`

  if (!campeon || imagenRota === campeon.imagen)
    return <span className={`${clases} retrato--marcador`} role="img" aria-label={texto} title={texto} data-testid="campeon-marcador" />
  return (
    <img
      className={clases}
      src={campeon.imagen}
      alt={texto}
      title={texto}
      width={tamano}
      height={tamano}
      loading="lazy"
      referrerPolicy="no-referrer"
      onError={() => setImagenRota(campeon.imagen)}
    />
  )
}
