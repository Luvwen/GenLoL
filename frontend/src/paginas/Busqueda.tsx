import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { ApiError } from '../api/cliente'
import { obtenerPerfil } from '../api/perfiles'
import { Boton } from '../componentes/Boton'
import { CampoTexto } from '../componentes/CampoTexto'
import { ErrorEstado } from '../componentes/Estados'
import { SelectorRegion } from '../componentes/SelectorRegion'
import { useIdioma } from '../i18n/idioma'
import { regionGuardada, type CodigoRegion } from '../regiones'
import { guardarReciente } from '../recientes'
import { parsearRiotId } from '../riotId'
import { rutaPerfil } from '../rutas'

type Estado =
  | { tipo: 'inicial' }
  | { tipo: 'invalido' }
  | { tipo: 'buscando' }
  | { tipo: 'noEncontrado' }
  | { tipo: 'esperar'; segundos: number }
  | { tipo: 'error' }

/** Tiempo mínimo entre envíos: frena el martilleo aunque la respuesta llegue enseguida. */
export const INTERVALO_MINIMO_MS = 1000

type Props = {
  /** Para tests. */
  intervaloMinimoMs?: number
}

/** Formulario de búsqueda por Riot ID y región (KAN-22). */
export function Busqueda({ intervaloMinimoMs = INTERVALO_MINIMO_MS }: Props) {
  const { t } = useIdioma()
  const navegar = useNavigate()
  const [texto, setTexto] = useState('')
  const [region, setRegion] = useState<CodigoRegion>(regionGuardada)
  const [estado, setEstado] = useState<Estado>({ tipo: 'inicial' })
  const pedido = useRef<AbortController | null>(null)
  const campo = useRef<HTMLInputElement>(null)
  // Bloqueo entre envíos (intervalo mínimo, o los segundos de un 429). Ref para leerlo sin esperar al render.
  const [bloqueado, setBloqueado] = useState(false)
  const bloqueadoRef = useRef(false)
  const temporizador = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)

  const bloquear = useCallback((ms: number) => {
    clearTimeout(temporizador.current)
    if (ms <= 0) return
    bloqueadoRef.current = true
    setBloqueado(true)
    temporizador.current = setTimeout(() => {
      bloqueadoRef.current = false
      setBloqueado(false)
    }, ms)
  }, [])

  useEffect(
    () => () => {
      pedido.current?.abort()
      clearTimeout(temporizador.current)
    },
    [],
  )

  async function buscar() {
    if (bloqueadoRef.current) return
    const riotId = parsearRiotId(texto)
    if (!riotId) {
      setEstado({ tipo: 'invalido' })
      campo.current?.focus()
      return
    }
    bloquear(intervaloMinimoMs)
    pedido.current?.abort()
    const controller = new AbortController()
    pedido.current = controller
    setEstado({ tipo: 'buscando' })
    try {
      const perfil = await obtenerPerfil(region, riotId, controller.signal)
      // La región real del Perfil manda: puede no ser la elegida (docs/api-lectura.md).
      // Solo se recuerda una búsqueda exitosa: un 404 o un error no llegan acá (KAN-51).
      guardarReciente({ region: perfil.region, nombre: perfil.nombre, tag: perfil.etiqueta })
      navegar(rutaPerfil(perfil.region, { nombre: perfil.nombre, etiqueta: perfil.etiqueta }))
    } catch (e) {
      if (controller.signal.aborted) return
      if (e instanceof ApiError && e.codigo === 'PERFIL_NO_ENCONTRADO') setEstado({ tipo: 'noEncontrado' })
      else if (e instanceof ApiError && e.estado === 429) {
        // Acotado: un Retry-After enorme desbordaría setTimeout y desbloquearía al instante.
        const segundos = Math.min(e.reintentarEnSegundos ?? 60, 3600)
        bloquear(segundos * 1000)
        setEstado({ tipo: 'esperar', segundos })
      } else setEstado({ tipo: 'error' })
    }
  }

  function alEnviar(evento: FormEvent) {
    evento.preventDefault()
    if (estado.tipo !== 'buscando') void buscar()
  }

  const buscando = estado.tipo === 'buscando'
  return (
    <form className="busqueda" onSubmit={alEnviar} noValidate aria-label={t('busqueda.titulo')}>
      <div className="busqueda__campos">
        <CampoTexto
          ref={campo}
          etiqueta={t('busqueda.riotId')}
          placeholder={t('busqueda.ejemplo')}
          value={texto}
          onChange={(e) => {
            setTexto(e.target.value)
            if (estado.tipo === 'invalido') setEstado({ tipo: 'inicial' })
          }}
          autoComplete="off"
          spellCheck={false}
          maxLength={40}
          error={estado.tipo === 'invalido' ? t('busqueda.formatoInvalido') : undefined}
          ayuda={estado.tipo === 'invalido' ? undefined : t('busqueda.ayuda')}
          className="busqueda__riot-id"
        />
        <SelectorRegion valor={region} onCambio={setRegion} />
        <Boton type="submit" cargando={buscando} disabled={bloqueado} className="busqueda__boton">
          {t('busqueda.buscar')}
        </Boton>
      </div>
      {/* Una sola región viva por aviso: polite para el progreso, alert para los resultados. */}
      <div aria-live="polite" className="busqueda__estado">
        {buscando && <p className="busqueda__nota">{t('busqueda.buscando')}</p>}
      </div>
      <div className="busqueda__avisos">
        {estado.tipo === 'noEncontrado' && (
          <p className="busqueda__aviso" role="alert">
            {t('busqueda.noEncontrado')}
          </p>
        )}
        {estado.tipo === 'esperar' && (
          <p className="busqueda__aviso" role="alert">
            {t('busqueda.esperar').replace('{segundos}', String(estado.segundos))}
          </p>
        )}
        {estado.tipo === 'error' && (
          <ErrorEstado texto={t('busqueda.error')} onReintentar={() => void buscar()} reintentarDeshabilitado={bloqueado} />
        )}
      </div>
    </form>
  )
}
