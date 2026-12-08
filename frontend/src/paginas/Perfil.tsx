import { useCallback, useEffect, useState, useTransition } from 'react'
import { useLoaderData, useSearchParams, type LoaderFunctionArgs } from 'react-router'
import { ApiError } from '../api/cliente'
import {
  obtenerPerfil,
  obtenerResumen,
  type ColaHistorial,
  type FiltrosHistorial as Filtros,
  type Perfil as DatosPerfil,
  type ResultadoActualizacion,
} from '../api/perfiles'
import { Boton } from '../componentes/Boton'
import { Centinela } from '../componentes/Centinela'
import { ColumnaLateral } from '../componentes/ColumnaLateral'
import { EncabezadoPerfil } from '../componentes/EncabezadoPerfil'
import { Cargando, ErrorEstado, Vacio } from '../componentes/Estados'
import { FilaPartida } from '../componentes/FilaPartida'
import { FiltrosHistorial, ID_PANEL, idPestana } from '../componentes/FiltrosHistorial'
import { ProveedorRecursos } from '../componentes/Recursos'
import { ResumenHistorial } from '../componentes/ResumenHistorial'
import { filtrosDeUrl, parametrosDeFiltros, sinFiltros } from '../historial'
import { useIdioma } from '../i18n/idioma'
import { esRegion, type CodigoRegion } from '../regiones'
import { riotIdDeRuta, type RiotId } from '../riotId'
import { soloSiCambiaLaRuta } from './cargas'
import { NoEncontrada } from './NoEncontrada'
import { useGeneracion } from './useGeneracion'
import { useHistorial } from './useHistorial'
import { useRecarga } from './useRecarga'

/** Resultado del GET del Perfil: cada desenlace es un estado de la pantalla, el loader nunca lanza. */
type CargaPerfil = { tipo: 'listo'; perfil: DatosPerfil } | { tipo: 'noEncontrado' } | { tipo: 'error' }

type DatosRuta = { tipo: 'invalida' } | { tipo: 'valida'; region: CodigoRegion; riotId: RiotId; carga: CargaPerfil }

/**
 * Loader del Perfil (KAN-62). La URL se valida antes de pedir nada: región fuera de la lista o Riot ID
 * mal formado es "no encontrada" sin llamar a la API. Mientras espera, el layout muestra la carga;
 * salir antes de que llegue cancela el GET con la señal del loader.
 */
export async function cargarPerfil({ params, request }: LoaderFunctionArgs): Promise<DatosRuta> {
  const riotId = params.riotId ? riotIdDeRuta(params.riotId) : null
  const { region } = params
  if (!riotId || !esRegion(region)) return { tipo: 'invalida' }
  const carga = await obtenerPerfil(region, riotId, request.signal).then(
    (perfil): CargaPerfil => ({ tipo: 'listo', perfil }),
    (e: unknown): CargaPerfil =>
      e instanceof ApiError && e.codigo === 'PERFIL_NO_ENCONTRADO' ? { tipo: 'noEncontrado' } : { tipo: 'error' },
  )
  return { tipo: 'valida', region, riotId, carga }
}

/** Datos de la ruta del Perfil, para el router de la app y los tests. */
export const rutaDatosPerfil = {
  loader: cargarPerfil,
  shouldRevalidate: soloSiCambiaLaRuta,
  // Primera carga de la app directo en un Perfil: el layout se ve y, en su lugar, la carga.
  hydrateFallbackElement: <Cargando />,
}

/** Pantalla de Perfil e historial (KAN-23). */
export function Perfil() {
  const datos = useLoaderData<typeof cargarPerfil>()
  if (datos.tipo === 'invalida') return <NoEncontrada />
  const { region, riotId } = datos
  // key: otra persona u otra región es otra pantalla, sin estado heredado.
  return <PantallaPerfil key={`${region}/${riotId.nombre}#${riotId.etiqueta}`} datos={datos} />
}

function PantallaPerfil({ datos }: { datos: Extract<DatosRuta, { tipo: 'valida' }> }) {
  const { region, riotId, carga: cargaPerfil } = datos
  const { t } = useIdioma()
  const [parametros, setParametros] = useSearchParams()
  // Los filtros viven en la URL (validados contra listas cerradas): atrás/adelante los recupera.
  const filtros = filtrosDeUrl(parametros)
  // Cada revalidación trae otros datos de la ruta: la generación numera las cargas del Perfil.
  const recarga = useGeneracion(datos)
  // Reintentar muestra la carga en lugar del error; Actualizar deja la cabecera y recarga la lista.
  const [recargando, recargar] = useRecarga<'reintento' | 'actualizacion'>(datos)
  const [nuevas, setNuevas] = useState<number | null>(null)

  const perfilAlDia = cargaPerfil.tipo === 'listo' && recargando !== 'actualizacion'
  // Las páginas con filtros se piden cuando el Perfil ya existe: si el GET lo está importando,
  // /partidas todavía daría 404. Hasta entonces, los filtros esperan con la lista en carga.
  const historial = useHistorial({
    region,
    riotId,
    filtros: perfilAlDia ? filtros : {},
    inicial: perfilAlDia ? cargaPerfil.perfil.historial : null,
    recarga: perfilAlDia ? recarga : -1,
  })
  const listaVigente = perfilAlDia && historial
  const masJugados = useMasJugados(region, riotId, filtros.cola, perfilAlDia ? recarga : -1)

  // Cambiar un filtro no es urgente: la lista nueva puede esperar sin bloquear los controles (KAN-65).
  const [cambiandoFiltros, iniciarCambio] = useTransition()
  const cambiarFiltros = useCallback(
    (nuevos: Filtros) => iniciarCambio(() => setParametros(parametrosDeFiltros(nuevos), { replace: false })),
    [setParametros],
  )

  const alActualizar = useCallback(
    ({ partidasNuevas }: ResultadoActualizacion) => {
      setNuevas(partidasNuevas)
      // Las nuevas aparecen arriba: la lista se reinicia con el Perfil recargado.
      recargar('actualizacion')
    },
    [recargar],
  )

  if (recargando === 'reintento') return <Cargando />
  if (cargaPerfil.tipo === 'noEncontrado') return <NoEncontrada />
  if (cargaPerfil.tipo === 'error')
    return (
      <ErrorEstado
        onReintentar={() => recargar('reintento')}
      />
    )

  const { perfil } = cargaPerfil
  const estado = listaVigente ? historial.estado : 'cargando'
  const items = listaVigente ? historial.items : []
  const hayMarcadas = items.some((p) => p.marcada)
  const jugador = { nombre: perfil.nombre, etiqueta: perfil.etiqueta }
  const regionFila = esRegion(perfil.region) ? perfil.region : region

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
          <FiltrosHistorial
            filtros={filtros}
            onCambio={cambiarFiltros}
            campeonesVistos={[...new Set(items.map((p) => p.campeonId))]}
            masJugados={masJugados}
          />

          {/* Fuera de la rama "listo": cambiar un filtro no vuelve a cargar ni hace parpadear los íconos. */}
          <ProveedorRecursos>
            <div
              id={ID_PANEL}
              role="tabpanel"
              aria-labelledby={idPestana(filtros.cola)}
              aria-busy={cambiandoFiltros || undefined}
              className="historial-panel"
            >
              {estado === 'cargando' && <Cargando />}
              {estado === 'error' && <ErrorEstado onReintentar={historial.reintentar} />}
              {estado === 'listo' &&
                (items.length === 0 ? (
                  <Vacio texto={sinFiltros(filtros) ? t('perfil.sinPartidas') : t('filtros.sinResultados')} />
                ) : (
                  <>
                    <ResumenHistorial partidas={items} />
                    <ol className="historial">
                      {items.map((partida) => (
                        <FilaPartida key={partida.id} partida={partida} jugador={jugador} region={regionFila} />
                      ))}
                    </ol>
                    <FinDeLista historial={historial} />
                  </>
                ))}

              {hayMarcadas && (
                <p className="perfil__leyenda">
                  <span className="marca" aria-hidden="true">
                    !
                  </span>
                  {t('partida.marcadaExplicacion')}
                </p>
              )}
            </div>
          </ProveedorRecursos>
        </section>
      </div>
      <p className="perfil__origen">{t('perfil.origen')}</p>
    </div>
  )
}

/**
 * Más jugados de la pestaña activa del historial (KAN-58), de /resumen: van arriba en el filtro de
 * campeón. Se piden cuando el Perfil ya existe (recarga >= 0); si fallan, el filtro queda alfabético.
 */
function useMasJugados(region: CodigoRegion, riotId: RiotId, cola: ColaHistorial | undefined, recarga: number): number[] {
  const [estado, setEstado] = useState<{ clave: string; ids: number[] } | null>(null)
  // Primitivos: riotId llega como objeto nuevo en cada render.
  const { nombre, etiqueta } = riotId
  const clave = `${region}/${nombre}#${etiqueta}/${cola ?? 'todas'}/${recarga}`
  useEffect(() => {
    if (recarga < 0) return
    const controller = new AbortController()
    obtenerResumen(region, { nombre, etiqueta }, cola, controller.signal).then(
      (resumen) => {
        const ids = (Array.isArray(resumen?.campeones) ? resumen.campeones : [])
          .map((c) => c?.campeonId)
          .filter((id): id is number => Number.isInteger(id) && id > 0)
        setEstado({ clave, ids })
      },
      () => {
        // Sin el resumen el filtro sigue funcionando, solo sin los más jugados arriba.
        if (!controller.signal.aborted) setEstado({ clave, ids: [] })
      },
    )
    return () => controller.abort()
  }, [clave, region, nombre, etiqueta, cola, recarga])
  return estado?.clave === clave ? estado.ids : []
}

/** Centinela del scroll infinito más su alternativa accesible: el botón "Cargar más". */
function FinDeLista({ historial }: { historial: ReturnType<typeof useHistorial> }) {
  const { t } = useIdioma()
  const { items, hayMas, mas, cargarMas } = historial
  return (
    <div className="historial__fin">
      <Centinela onVisible={cargarMas} version={items.length} activo={hayMas && mas === null} />
      {/* Siempre montado: anuncia cuántas hay cargadas y si llegó el final. */}
      <p className="solo-lector" role="status">
        {mas === 'cargando'
          ? t('historial.cargandoMas')
          : t('historial.cargadas').replace('{n}', String(items.length)) + (hayMas ? '' : ` ${t('historial.fin')}`)}
      </p>
      {mas === 'error' && (
        <p className="historial__error" role="alert">
          {t('historial.errorMas')}
        </p>
      )}
      {hayMas ? (
        <Boton variante="secundario" onClick={cargarMas} cargando={mas === 'cargando'}>
          {mas === 'cargando' ? t('historial.cargandoMas') : mas === 'error' ? t('estado.reintentar') : t('historial.cargarMas')}
        </Boton>
      ) : (
        <p className="historial__final">{t('historial.fin')}</p>
      )}
    </div>
  )
}

function textoNuevas(cantidad: number, t: ReturnType<typeof useIdioma>['t']): string {
  if (cantidad === 0) return t('actualizar.sinNuevas')
  if (cantidad === 1) return t('actualizar.nuevaUna')
  return t('actualizar.nuevas').replace('{cantidad}', String(cantidad))
}
