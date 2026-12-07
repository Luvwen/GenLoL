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
import { ColumnaLateral } from '../componentes/ColumnaLateral'
import { EncabezadoPerfil } from '../componentes/EncabezadoPerfil'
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

/** El Perfil se pide una vez por montaje y por cada recarga (Actualizar, reintento). */
type CargaPerfil =
  | { tipo: 'cargando' }
  | { tipo: 'listo'; perfil: DatosPerfil; recarga: number }
  | { tipo: 'noEncontrado' }
  | { tipo: 'error' }

/** Páginas 1+ del historial. Cada resultado sabe de qué página y de qué recarga es. */
type CargaPagina = { pagina: number; recarga: number; reintento: number } & (
  | { tipo: 'listo'; datos: Pagina<PartidaResumen> }
  | { tipo: 'error' }
)

function PantallaPerfil({ region, riotId }: { region: CodigoRegion; riotId: RiotId }) {
  const { t } = useIdioma()
  const [parametros, setParametros] = useSearchParams()
  // La página vive en la URL: al volver del detalle (o con atrás/adelante) se recupera la misma.
  const pagina = paginaDe(parametros.get('pagina'))
  const [recarga, setRecarga] = useState(0)
  const [cargaPerfil, setCargaPerfil] = useState<CargaPerfil>({ tipo: 'cargando' })
  const [reintentosLista, setReintentosLista] = useState(0)
  const [cargaPagina, setCargaPagina] = useState<CargaPagina | null>(null)
  const [nuevas, setNuevas] = useState<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    obtenerPerfil(region, riotId, controller.signal).then(
      (perfil) => setCargaPerfil({ tipo: 'listo', perfil, recarga }),
      (e: unknown) => {
        if (controller.signal.aborted) return
        setCargaPerfil(e instanceof ApiError && e.codigo === 'PERFIL_NO_ENCONTRADO' ? { tipo: 'noEncontrado' } : { tipo: 'error' })
      },
    )
    return () => controller.abort()
  }, [region, riotId, recarga])

  // La primera página llega con el Perfil; las demás se piden aparte (nunca importan), cuando el
  // Perfil ya existe: si el GET lo está importando, /partidas todavía daría 404.
  const perfilListo = cargaPerfil.tipo === 'listo'
  useEffect(() => {
    if (pagina === 0 || !perfilListo) return
    const controller = new AbortController()
    const id = { pagina, recarga, reintento: reintentosLista }
    obtenerHistorial(region, riotId, pagina, controller.signal).then(
      (datos) => setCargaPagina({ tipo: 'listo', ...id, datos }),
      () => {
        if (!controller.signal.aborted) setCargaPagina({ tipo: 'error', ...id })
      },
    )
    return () => controller.abort()
  }, [region, riotId, pagina, recarga, reintentosLista, perfilListo])

  const irAPagina = useCallback(
    (nueva: number) => {
      setParametros(nueva === 0 ? {} : { pagina: String(nueva) })
      window.scrollTo({ top: 0 })
    },
    [setParametros],
  )

  const alActualizar = useCallback(
    ({ partidasNuevas }: ResultadoActualizacion) => {
      setNuevas(partidasNuevas)
      // Las nuevas aparecen arriba: primera página y Perfil recargado.
      if (pagina !== 0) irAPagina(0)
      setRecarga((n) => n + 1)
    },
    [pagina, irAPagina],
  )

  if (cargaPerfil.tipo === 'cargando') return <Cargando />
  if (cargaPerfil.tipo === 'noEncontrado') return <NoEncontrada />
  if (cargaPerfil.tipo === 'error')
    return (
      <ErrorEstado
        onReintentar={() => {
          setCargaPerfil({ tipo: 'cargando' })
          setRecarga((n) => n + 1)
        }}
      />
    )

  const { perfil } = cargaPerfil
  const perfilAlDia = cargaPerfil.recarga === recarga
  // Solo se muestran datos de la página y la recarga actuales: nunca filas de otra página.
  const vigente =
    cargaPagina &&
    cargaPagina.pagina === pagina &&
    cargaPagina.recarga === recarga &&
    cargaPagina.reintento === reintentosLista
      ? cargaPagina
      : null
  const lista: { tipo: 'cargando' } | { tipo: 'error' } | { tipo: 'listo'; datos: Pagina<PartidaResumen> } =
    pagina === 0
      ? perfilAlDia
        ? { tipo: 'listo', datos: perfil.historial }
        : { tipo: 'cargando' }
      : (vigente ?? { tipo: 'cargando' })
  const hayMarcadas = lista.tipo === 'listo' && lista.datos.items.some((p) => p.marcada)

  return (
    <div className="perfil">
      <EncabezadoPerfil perfil={perfil} region={region} riotId={riotId} onActualizado={alActualizar} />

      {/* Siempre montado: los lectores anuncian el cambio de texto, no una región que aparece. */}
      <p className={nuevas !== null && perfilAlDia ? 'perfil__aviso' : 'solo-lector'} role="status">
        {nuevas !== null && perfilAlDia ? textoNuevas(nuevas, t) : ''}
      </p>

      <div className="perfil__cuerpo">
        <ColumnaLateral perfil={perfil} region={region} riotId={riotId} recarga={recarga} />
        <section className="perfil__principal" aria-labelledby="perfil-historial">
          <h2 id="perfil-historial" className="perfil__subtitulo">{t('perfil.historial')}</h2>
          {lista.tipo === 'cargando' && <Cargando />}
          {lista.tipo === 'error' && <ErrorEstado onReintentar={() => setReintentosLista((n) => n + 1)} />}
          {lista.tipo === 'listo' &&
            (lista.datos.items.length === 0 ? (
              <Vacio texto={pagina === 0 ? t('perfil.sinPartidas') : t('perfil.paginaVacia')} />
            ) : (
              <ol className="historial">
                {lista.datos.items.map((partida) => (
                  <FilaPartida
                    key={partida.id}
                    partida={partida}
                    jugador={{ nombre: perfil.nombre, etiqueta: perfil.etiqueta }}
                    region={esRegion(perfil.region) ? perfil.region : region}
                  />
                ))}
              </ol>
            ))}

          {hayMarcadas && (
            <p className="perfil__leyenda">
              <span className="marca" aria-hidden="true">
                !
              </span>
              {t('partida.marcadaExplicacion')}
            </p>
          )}

          {(pagina > 0 || (lista.tipo === 'listo' && lista.datos.hayMas)) && (
            <nav className="paginacion" aria-label={t('perfil.paginacion')}>
              <Boton variante="secundario" disabled={pagina === 0} onClick={() => irAPagina(pagina - 1)}>
                {t('perfil.anterior')}
              </Boton>
              <span className="paginacion__actual">{t('perfil.pagina').replace('{pagina}', String(pagina + 1))}</span>
              <Boton
                variante="secundario"
                disabled={!(lista.tipo === 'listo' && lista.datos.hayMas)}
                onClick={() => irAPagina(pagina + 1)}
              >
                {t('perfil.siguiente')}
              </Boton>
            </nav>
          )}
        </section>
      </div>
      <p className="perfil__origen">{t('perfil.origen')}</p>
    </div>
  )
}

function textoNuevas(cantidad: number, t: ReturnType<typeof useIdioma>['t']): string {
  if (cantidad === 0) return t('actualizar.sinNuevas')
  if (cantidad === 1) return t('actualizar.nuevaUna')
  return t('actualizar.nuevas').replace('{cantidad}', String(cantidad))
}

function paginaDe(valor: string | null): number {
  const n = Number(valor)
  return Number.isInteger(n) && n >= 0 && n <= PAGINA_MAXIMA ? n : 0
}
