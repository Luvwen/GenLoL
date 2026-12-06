import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { ApiError } from '../api/cliente'
import { obtenerPerfil } from '../api/perfiles'
import { Boton } from '../componentes/Boton'
import { CampoTexto } from '../componentes/CampoTexto'
import { ErrorEstado } from '../componentes/Estados'
import { SelectorRegion } from '../componentes/SelectorRegion'
import { useIdioma } from '../i18n/idioma'
import { regionGuardada, type CodigoRegion } from '../regiones'
import { parsearRiotId } from '../riotId'
import { rutaPerfil } from '../rutas'

type Estado =
  | { tipo: 'inicial' }
  | { tipo: 'invalido' }
  | { tipo: 'buscando' }
  | { tipo: 'noEncontrado' }
  | { tipo: 'esperar'; segundos: number }
  | { tipo: 'error' }

/** Formulario de búsqueda por Riot ID y región (KAN-22). */
export function Busqueda() {
  const { t } = useIdioma()
  const navegar = useNavigate()
  const [texto, setTexto] = useState('')
  const [region, setRegion] = useState<CodigoRegion>(regionGuardada)
  const [estado, setEstado] = useState<Estado>({ tipo: 'inicial' })
  const pedido = useRef<AbortController | null>(null)

  useEffect(() => () => pedido.current?.abort(), [])

  async function buscar() {
    const riotId = parsearRiotId(texto)
    if (!riotId) {
      setEstado({ tipo: 'invalido' })
      return
    }
    pedido.current?.abort()
    const controller = new AbortController()
    pedido.current = controller
    setEstado({ tipo: 'buscando' })
    try {
      const perfil = await obtenerPerfil(region, riotId, controller.signal)
      // La región real del Perfil manda: puede no ser la elegida (docs/api-lectura.md).
      navegar(rutaPerfil(perfil.region, { nombre: perfil.nombre, etiqueta: perfil.etiqueta }), { state: { perfil } })
    } catch (e) {
      if (controller.signal.aborted) return
      if (e instanceof ApiError && e.codigo === 'PERFIL_NO_ENCONTRADO') setEstado({ tipo: 'noEncontrado' })
      else if (e instanceof ApiError && e.estado === 429) setEstado({ tipo: 'esperar', segundos: e.reintentarEnSegundos ?? 60 })
      else setEstado({ tipo: 'error' })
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
        <Boton type="submit" cargando={buscando} className="busqueda__boton">
          {t('busqueda.buscar')}
        </Boton>
      </div>
      <div aria-live="polite" className="busqueda__estado">
        {buscando && <p className="busqueda__nota">{t('busqueda.buscando')}</p>}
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
        {estado.tipo === 'error' && <ErrorEstado texto={t('busqueda.error')} onReintentar={() => void buscar()} />}
      </div>
    </form>
  )
}
