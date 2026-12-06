import { useCallback, useEffect, useState } from 'react'
import { useParams, useSearchParams } from 'react-router'
import { ApiError } from '../api/cliente'
import {
  obtenerHistorial,
  obtenerPerfil,
  type Pagina,
  type PartidaResumen,
  type Perfil as DatosPerfil,
  type ResultadoActualizacion,
} from '../api/perfiles'
import { Boton } from '../componentes/Boton'
import { BotonActualizar } from '../componentes/BotonActualizar'
import { Cargando, ErrorEstado, Vacio } from '../componentes/Estados'
import { FilaPartida } from '../componentes/FilaPartida'
import { useIdioma } from '../i18n/idioma'
import { esRegion, type CodigoRegion } from '../regiones'
import { riotIdDeRuta, type RiotId } from '../riotId'
import { NoEncontrada } from './NoEncontrada'

const PAGINA_MAXIMA = 500

/** Pantalla de Perfil e historial (KAN-23). La URL valida región y Riot ID antes de pedir nada. */
export function Perfil() {
  const { region, riotId } = useParams()
  const id = riotId ? riotIdDeRuta(riotId) : null
  if (!id || !esRegion(region)) return <NoEncontrada />
  // key: otra persona u otra región es otra pantalla, sin estado heredado.
  return <PantallaPerfil key={`${region}/${riotId}`} region={region} riotId={id} />
}

type Carga =
  | { tipo: 'cargando' }
  | { tipo: 'listo'; perfil: DatosPerfil; historial: Pagina<PartidaResumen> }
  | { tipo: 'noEncontrado' }
  | { tipo: 'error' }

function PantallaPerfil({ region, riotId }: { region: CodigoRegion; riotId: RiotId }) {
  const { t } = useIdioma()
  const [parametros, setParametros] = useSearchParams()
  // La página vive en la URL: al volver del detalle se recupera la misma.
  const pagina = paginaDe(parametros.get('pagina'))
  const [carga, setCarga] = useState<Carga>({ tipo: 'cargando' })
  const [recargas, setRecargas] = useState(0)
  const [nuevas, setNuevas] = useState<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    ;(async () => {
      try {
        const perfil = await obtenerPerfil(region, riotId, controller.signal)
        const historial =
          pagina === 0 ? perfil.historial : await obtenerHistorial(region, riotId, pagina, controller.signal)
        setCarga({ tipo: 'listo', perfil, historial })
      } catch (e) {
        if (controller.signal.aborted) return
        setCarga(e instanceof ApiError && e.codigo === 'PERFIL_NO_ENCONTRADO' ? { tipo: 'noEncontrado' } : { tipo: 'error' })
      }
    })()
    return () => controller.abort()
  }, [region, riotId, pagina, recargas])

  const irAPagina = useCallback(
    (nueva: number) => {
      setCarga({ tipo: 'cargando' })
      setParametros(nueva === 0 ? {} : { pagina: String(nueva) })
      window.scrollTo({ top: 0 })
    },
    [setParametros],
  )

  const alActualizar = useCallback(
    ({ partidasNuevas }: ResultadoActualizacion) => {
      setNuevas(partidasNuevas)
      // Las nuevas aparecen arriba: se vuelve a la primera página y se recarga.
      if (pagina !== 0) irAPagina(0)
      setRecargas((n) => n + 1)
    },
    [pagina, irAPagina],
  )

  if (carga.tipo === 'cargando') return <Cargando />
  if (carga.tipo === 'noEncontrado') return <NoEncontrada />
  if (carga.tipo === 'error')
    return (
      <ErrorEstado
        onReintentar={() => {
          setCarga({ tipo: 'cargando' })
          setRecargas((n) => n + 1)
        }}
      />
    )

  const { perfil, historial } = carga
  return (
    <div className="perfil">
      <header className="perfil__cabecera">
        <div>
          <h1 className="perfil__nombre">
            {perfil.nombre}
            <span className="perfil__etiqueta">#{perfil.etiqueta}</span>
          </h1>
          <p className="perfil__region">{t(`region.${esRegion(perfil.region) ? perfil.region : region}`)}</p>
        </div>
        <BotonActualizar
          region={region}
          riotId={riotId}
          proximaActualizacion={perfil.proximaActualizacion}
          onActualizado={alActualizar}
        />
      </header>

      {nuevas !== null && (
        <p className="perfil__aviso" role="status">
          {nuevas === 0 ? t('actualizar.sinNuevas') : t('actualizar.nuevas').replace('{cantidad}', String(nuevas))}
        </p>
      )}

      <h2 className="perfil__subtitulo">{t('perfil.historial')}</h2>
      {historial.items.length === 0 ? (
        <Vacio texto={pagina === 0 ? t('perfil.sinPartidas') : t('perfil.paginaVacia')} />
      ) : (
        <ol className="historial">
          {historial.items.map((partida) => (
            <FilaPartida key={partida.id} partida={partida} />
          ))}
        </ol>
      )}

      {(pagina > 0 || historial.hayMas) && (
        <nav className="paginacion" aria-label={t('perfil.paginacion')}>
          <Boton variante="secundario" disabled={pagina === 0} onClick={() => irAPagina(pagina - 1)}>
            {t('perfil.anterior')}
          </Boton>
          <span className="paginacion__actual">{t('perfil.pagina').replace('{pagina}', String(pagina + 1))}</span>
          <Boton variante="secundario" disabled={!historial.hayMas} onClick={() => irAPagina(pagina + 1)}>
            {t('perfil.siguiente')}
          </Boton>
        </nav>
      )}
      <p className="perfil__origen">{t('perfil.origen')}</p>
    </div>
  )
}

function paginaDe(valor: string | null): number {
  const n = Number(valor)
  return Number.isInteger(n) && n >= 0 && n <= PAGINA_MAXIMA ? n : 0
}
