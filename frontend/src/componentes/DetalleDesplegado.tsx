import { useEffect, useRef, useState } from 'react'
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
  const { t } = useIdioma()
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
      {partida ? <Contenido partida={partida} jugador={jugador} /> : error ? <ErrorEstado onReintentar={reintentar} /> : <Cargando />}
      <Link className="enlace detalle__ver" to={rutaPartida(id, jugador)}>
        {t('partida.ver')}
      </Link>
    </div>
  )
}

function Contenido({ partida, jugador }: { partida: Partida; jugador?: RiotId }) {
  const [vista, setVista] = useState<Vista>('equipos')
  // Empieza en el jugador del Perfil.
  const [elegido, setElegido] = useState<Participante | undefined>(() => jugador && participanteDe(partida, jugador))
  return (
    <ContenidoPartida
      partida={partida}
      vista={vista}
      elegido={elegido}
      nivel={3}
      onCambio={(nueva, p) => {
        setVista(nueva)
        setElegido(p)
      }}
    />
  )
}
