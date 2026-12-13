import { Link, useLoaderData, useSearchParams, type LoaderFunctionArgs } from 'react-router'
import { ApiError } from '../api/cliente'
import { ID_PARTIDA, obtenerPartida, type Participante, type Partida } from '../api/partidas'
import { ContenidoPartida } from '../componentes/ContenidoPartida'
import { Cargando, ErrorEstado } from '../componentes/Estados'
import { ProveedorRecursos } from '../componentes/Recursos'
import { useIdioma } from '../i18n/idioma'
import { esVista, participanteDe, type Vista } from '../detalle'
import { formatoDuracion, formatoFecha } from '../formato'
import { riotIdDeRuta, riotIdEnRuta } from '../riotId'
import { soloSiCambiaLaRuta } from './cargas'
import { NoEncontrada } from './NoEncontrada'
import { useRecarga } from './useRecarga'

/**
 * Detalle de una Partida (KAN-24, v2 en KAN-49): cabecera de la Partida y su contenido, el mismo que
 * se despliega en el historial (KAN-68). La pestaña y el jugador viven en la URL.
 */
/** Resultado del GET de la Partida: cada desenlace es un estado de la pantalla, el loader nunca lanza. */
type Carga = { tipo: 'listo'; partida: Partida } | { tipo: 'noEncontrada' } | { tipo: 'error' }

type DatosRuta = { tipo: 'invalida' } | { tipo: 'valida'; id: string; carga: Carga }

/** Loader del detalle (KAN-62): un id fuera de formato es "no encontrada" sin llamar a la API. */
export async function cargarPartida({ params, request }: LoaderFunctionArgs): Promise<DatosRuta> {
  const { id } = params
  if (!id || !ID_PARTIDA.test(id)) return { tipo: 'invalida' }
  const carga = await obtenerPartida(id, request.signal).then(
    (partida): Carga => ({ tipo: 'listo', partida }),
    (e: unknown): Carga => (e instanceof ApiError && e.codigo === 'PARTIDA_NO_ENCONTRADA' ? { tipo: 'noEncontrada' } : { tipo: 'error' }),
  )
  return { tipo: 'valida', id, carga }
}

/** Datos de la ruta del detalle, para el router de la app y los tests. */
export const rutaDatosPartida = {
  loader: cargarPartida,
  // Cambiar de pestaña o de jugador solo toca la query: no vuelve a pedir la Partida.
  shouldRevalidate: soloSiCambiaLaRuta,
  hydrateFallbackElement: <Cargando />,
}

export function DetallePartida() {
  const datos = useLoaderData<typeof cargarPartida>()
  if (datos.tipo === 'invalida') return <NoEncontrada />
  return <PantallaPartida key={datos.id} datos={datos} />
}

function PantallaPartida({ datos }: { datos: Extract<DatosRuta, { tipo: 'valida' }> }) {
  const { carga } = datos
  const { t, idioma } = useIdioma()
  const [parametros, setParametros] = useSearchParams()
  // Tras Reintentar se ve la carga hasta que llega la respuesta nueva.
  const [reintentando, recargar] = useRecarga<'reintento'>(datos)

  if (reintentando) return <Cargando />
  if (carga.tipo === 'noEncontrada') return <NoEncontrada />
  if (carga.tipo === 'error')
    return (
      <ErrorEstado
        onReintentar={() => recargar('reintento')}
      />
    )

  const { partida } = carga
  const buscado = riotIdDeRuta(parametros.get('jugador') ?? '')
  const elegido = buscado ? participanteDe(partida, buscado) : undefined
  // Vista en la URL; sin ella, el Resumen (KAN-68).
  const vistaUrl = parametros.get('vista')
  const vista: Vista = esVista(vistaUrl) ? vistaUrl : 'equipos'
  const irA = (nueva: Vista, p: Participante | undefined) =>
    setParametros(
      { ...(p ? { jugador: riotIdEnRuta({ nombre: p.nombre, etiqueta: p.etiqueta }) } : {}), vista: nueva },
      { replace: true },
    )

  return (
    <div className="detalle">
      <header className="detalle__cabecera">
        <h1 className="detalle__titulo">{partida.cola.nombre}</h1>
        <p className="detalle__meta">
          <time dateTime={partida.inicio}>{formatoFecha(partida.inicio, idioma)}</time> · {formatoDuracion(partida.duracionSegundos)}
          {' · '}
          {t('detalle.version').replace('{version}', partida.versionJuego)}
        </p>
      </header>

      <ProveedorRecursos>
        <ContenidoPartida partida={partida} vista={vista} elegido={elegido} ausente={buscado !== null && !elegido} onCambio={irA} />
      </ProveedorRecursos>

      <p className="perfil__origen">{t('perfil.origen')}</p>
      <Link className="enlace" to="/">
        {t('noEncontrada.volver')}
      </Link>
    </div>
  )
}
