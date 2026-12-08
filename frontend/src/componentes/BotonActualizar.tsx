import { useEffect, useRef, useState } from 'react'
import { ApiError } from '../api/cliente'
import { actualizarPerfil, type ResultadoActualizacion } from '../api/perfiles'
import { useIdioma } from '../i18n/idioma'
import type { CodigoRegion } from '../regiones'
import type { RiotId } from '../riotId'
import { Boton } from './Boton'

type Props = {
  region: CodigoRegion
  riotId: RiotId
  /** Del servidor: desde cuándo se puede volver a actualizar (null = ya se puede). */
  proximaActualizacion: string | null
  onActualizado: (resultado: ResultadoActualizacion) => void
  /** Para tests. */
  ahora?: () => number
}

/**
 * Tope de la espera mostrada. El instante del servidor se compara con el reloj local: si el reloj
 * del usuario va atrasado, el tope acota cuánto de más queda deshabilitado; si va adelantado, el
 * botón se habilita antes y el 429 del servidor (Retry-After) corrige la espera.
 */
const TOPE_ESPERA_MS = 10 * 60 * 1000

/** Botón "Actualizar" con carga, cooldown (tiempo restante del servidor) y error reintentable. */
export function BotonActualizar({ region, riotId, proximaActualizacion, onActualizado, ahora = Date.now }: Props) {
  const { t } = useIdioma()
  // Lo que dijo el servidor en la última respuesta de este botón (éxito o 429); manda el más lejano.
  const [esperaLocal, setEsperaLocal] = useState(0)
  const [momento, setMomento] = useState(ahora)
  const [estado, setEstado] = useState<'listo' | 'cargando' | 'error'>('listo')
  const pedido = useRef<AbortController | null>(null)

  // Si el servidor manda otra fecha (Perfil recargado), se vuelve a medir el reloj en ese render.
  const [proximaVista, setProximaVista] = useState(proximaActualizacion)
  if (proximaVista !== proximaActualizacion) {
    setProximaVista(proximaActualizacion)
    setMomento(ahora())
  }

  const disponibleEn = Math.max(instante(proximaActualizacion), esperaLocal)
  const restanteMs = Math.min(Math.max(disponibleEn - momento, 0), TOPE_ESPERA_MS)
  const enEspera = restanteMs > 0

  useEffect(() => () => pedido.current?.abort(), [])

  // Cuenta regresiva: cada segundo se mide contra el reloj (no acumula desfase).
  useEffect(() => {
    if (!enEspera) return
    const id = setInterval(() => setMomento(ahora()), 1000)
    return () => clearInterval(id)
  }, [enEspera, ahora])

  async function actualizar() {
    pedido.current?.abort()
    const controller = new AbortController()
    pedido.current = controller
    setEstado('cargando')
    try {
      const resultado = await actualizarPerfil(region, riotId, controller.signal)
      setEsperaLocal(instante(resultado.proximaActualizacion))
      setMomento(ahora())
      setEstado('listo')
      onActualizado(resultado)
    } catch (e) {
      if (controller.signal.aborted) return
      if (e instanceof ApiError && e.estado === 429) {
        const ya = ahora()
        setEsperaLocal(ya + Math.min((e.reintentarEnSegundos ?? 60) * 1000, TOPE_ESPERA_MS))
        setMomento(ya)
        setEstado('listo')
      } else setEstado('error')
    }
  }

  return (
    <div className="actualizar">
      <Boton variante="secundario" cargando={estado === 'cargando'} disabled={enEspera} onClick={() => void actualizar()}>
        {estado === 'cargando' ? t('actualizar.cargando') : t('actualizar.boton')}
      </Boton>
      {/* La cuenta regresiva no se anuncia cada segundo: solo el paso a espera y a disponible. */}
      <p className="actualizar__estado">{enEspera && t('actualizar.espera').replace('{tiempo}', formatoEspera(restanteMs))}</p>
      <p className="solo-lector" role="status">
        {enEspera ? t('actualizar.enEspera') : ''}
      </p>
      {estado === 'error' && !enEspera && (
        <p className="actualizar__error" role="alert">
          {t('actualizar.error')}
        </p>
      )}
    </div>
  )
}

function instante(iso: string | null): number {
  const ms = iso ? Date.parse(iso) : NaN
  return Number.isFinite(ms) ? ms : 0
}

function formatoEspera(ms: number): string {
  const total = Math.ceil(ms / 1000)
  return `${Math.floor(total / 60)}:${String(total % 60).padStart(2, '0')}`
}
