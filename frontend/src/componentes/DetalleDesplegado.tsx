import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { obtenerPartida, type Participante, type Partida } from '../api/partidas'
import { participanteDe, type Vista } from '../detalle'
import { useIdioma } from '../i18n/idioma'
import type { RiotId } from '../riotId'
import { rutaPartida } from '../rutas'
import { ContenidoPartida } from './ContenidoPartida'
import { Cargando, ErrorEstado } from './Estados'

/**
 * Detalle de una Partida dentro de su fila del historial (KAN-68). Pide la Partida al montarse y la
 * fila lo deja montado al cerrarse: reabrir no repite el pedido ni pierde la pestaña elegida. Si
 * falla, solo se reintenta a pedido del usuario; desmontar cancela el pedido.
 */
export function DetalleDesplegado({ id, jugador }: { id: string; jugador?: RiotId }) {
  const [partida, setPartida] = useState<Partida | null>(null)
  const [error, setError] = useState(false)
  const [intento, setIntento] = useState(0)
  const contenedor = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const controller = new AbortController()
    obtenerPartida(id, controller.signal).then(
      (p) => {
        if (!controller.signal.aborted) setPartida(p)
      },
      () => {
        if (!controller.signal.aborted) setError(true)
      },
    )
    return () => controller.abort()
  }, [id, intento])

  const reintentar = () => {
    // El botón se va con el error: sin esto, el foco se pierde en medio de la lista.
    contenedor.current?.focus()
    setError(false)
    setIntento((n) => n + 1)
  }

  return (
    <div ref={contenedor} tabIndex={-1} className="detalle detalle--fila">
      {partida ? (
        <Contenido partida={partida} jugador={jugador} enlace={<VerPartida id={id} jugador={jugador} pestana />} />
      ) : (
        <>
          {error ? <ErrorEstado onReintentar={reintentar} /> : <Cargando />}
          <VerPartida id={id} jugador={jugador} />
        </>
      )}
    </div>
  )
}

/**
 * "Ver Partida ↗" (KAN-84): con la Partida cargada va como 4ª pestaña, pero es un enlace que abre la
 * página completa en otra pestaña del navegador sin cambiar la vista del detalle.
 */
function VerPartida({ id, jugador, pestana = false }: { id: string; jugador?: RiotId; pestana?: boolean }) {
  const { t } = useIdioma()
  return (
    <Link
      className={pestana ? 'pestanas__pestana pestanas__enlace' : 'enlace detalle__ver'}
      to={rutaPartida(id, jugador)}
      target="_blank"
      rel="noopener noreferrer"
    >
      {t('partida.ver')}{' '}
      <span className="pestanas__flecha" aria-hidden="true">
        ↗
      </span>{' '}
      <span className="solo-lector">{t('enlace.nuevaPestana')}</span>
    </Link>
  )
}

function Contenido({ partida, jugador, enlace }: { partida: Partida; jugador?: RiotId; enlace: ReactNode }) {
  const [vista, setVista] = useState<Vista>('equipos')
  // Empieza en el jugador del Perfil.
  const [elegido, setElegido] = useState<Participante | undefined>(() => jugador && participanteDe(partida, jugador))
  return (
    <ContenidoPartida
      partida={partida}
      vista={vista}
      elegido={elegido}
      nivel={3}
      enlace={enlace}
      onCambio={(nueva, p) => {
        setVista(nueva)
        setElegido(p)
      }}
    />
  )
}
