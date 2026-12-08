import { useState } from 'react'
import { Link, useLoaderData, useRevalidator, useSearchParams, type LoaderFunctionArgs } from 'react-router'
import { ApiError } from '../api/cliente'
import { ID_PARTIDA, obtenerPartida, type Participante, type Partida, type Rasgos } from '../api/partidas'
import { RetratoCampeon } from '../componentes/Campeon'
import { EquipoPartida } from '../componentes/EquipoPartida'
import { Pestanas } from '../componentes/Pestanas'
import { ProveedorRecursos } from '../componentes/Recursos'
import { Desglose } from '../componentes/Desglose'
import { RasgosEstilo } from '../componentes/RasgosEstilo'
import { Cargando, ErrorEstado, Vacio } from '../componentes/Estados'
import { Tarjeta } from '../componentes/Tarjeta'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { equiposDe } from '../detalle'
import { formatoDuracion, formatoFecha, formatoNota } from '../formato'
import { riotIdDeRuta, riotIdEnRuta } from '../riotId'
import { soloSiCambiaLaRuta } from './cargas'
import { NoEncontrada } from './NoEncontrada'

/**
 * Detalle de una Partida (KAN-24, v2 en KAN-49): pestaña de equipos lado a lado con totales y
 * objetivos, y pestaña de Nota y rasgos para cualquier Participante.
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
  const { revalidate } = useRevalidator()
  // Los datos de los que se espera reemplazo tras Reintentar: mientras sigan vigentes, se ve la carga.
  const [reintentando, setReintentando] = useState<DatosRuta | null>(null)

  if (reintentando === datos) return <Cargando />
  if (carga.tipo === 'noEncontrada') return <NoEncontrada />
  if (carga.tipo === 'error')
    return (
      <ErrorEstado
        onReintentar={() => {
          setReintentando(datos)
          void revalidate()
        }}
      />
    )

  const { partida } = carga
  const buscado = riotIdDeRuta(parametros.get('jugador') ?? '')
  const elegido = buscado ? partida.participantes.find((p) => mismoJugador(p, buscado.nombre, buscado.etiqueta)) : undefined
  // Vista en la URL; sin ella, quien llega con un jugador (desde el historial) ve su Nota y rasgos.
  const vistaUrl = parametros.get('vista')
  const vista: Vista = esVista(vistaUrl) ? vistaUrl : buscado ? 'rasgos' : 'equipos'
  const irA = (nueva: Vista, p: Participante | undefined = elegido) =>
    setParametros(
      { ...(p ? { jugador: riotIdEnRuta({ nombre: p.nombre, etiqueta: p.etiqueta }) } : {}), vista: nueva },
      { replace: true },
    )
  // Sin jugador elegido, la pestaña de rasgos muestra al primero por Puesto.
  const enRasgos = elegido ?? partida.participantes[0]
  const equipos = equiposDe(partida)
  const maximoDano = Math.max(0, ...partida.participantes.map((p) => (Number.isFinite(p.danoCampeones) ? p.danoCampeones : 0)))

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

      <AvisoPartida partida={partida} />
      {buscado && !elegido && <p className="aviso">{t('detalle.jugadorAusente')}</p>}

      <Pestanas
        etiqueta={t('detalle.vistas')}
        pestanas={VISTAS.map((v) => ({ id: `detalle-vista-${v}`, texto: t(`detalle.vista.${v}`) }))}
        activa={VISTAS.indexOf(vista)}
        onCambio={(i) => irA(VISTAS[i])}
        idPanel="detalle-panel"
      />

      <ProveedorRecursos>
        <div id="detalle-panel" role="tabpanel" aria-labelledby={`detalle-vista-${vista}`} className="detalle__panel">
          {vista === 'equipos' ? (
            partida.participantes.length === 0 ? (
              <Vacio texto={t('detalle.sinParticipantes')} />
            ) : (
              <>
                <p className="detalle__ayuda">{t('detalle.ayudaEquipos')}</p>
                <div className="equipos-partida">
                  {equipos.map((e) => (
                    <EquipoPartida
                      key={e.equipo}
                      equipo={e}
                      participantes={partida.participantes.filter((p) => p.equipo === e.equipo)}
                      maximoDano={maximoDano}
                      elegido={elegido}
                      onElegir={(p) => irA('rasgos', p)}
                    />
                  ))}
                </div>
              </>
            )
          ) : enRasgos ? (
            <>
              <label className="selector detalle__selector">
                <span className="selector__etiqueta">{t('detalle.participante')}</span>
                <select
                  className="selector__control"
                  value={partida.participantes.indexOf(enRasgos)}
                  onChange={(e) => irA('rasgos', partida.participantes[Number(e.target.value)])}
                >
                  {equipos.map((e) => (
                    <optgroup key={e.equipo} label={t(e.equipo === 100 ? 'detalle.equipoAzul' : 'detalle.equipoRojo')}>
                      {partida.participantes.map((p, i) =>
                        p.equipo === e.equipo ? (
                          <option key={i} value={i}>
                            {`${p.nombre}#${p.etiqueta}`}
                          </option>
                        ) : null,
                      )}
                    </optgroup>
                  ))}
                </select>
              </label>
              <TarjetaJugador participante={enRasgos} partida={partida} />
            </>
          ) : (
            <Vacio texto={t('detalle.sinParticipantes')} />
          )}
        </div>
      </ProveedorRecursos>

      <p className="perfil__origen">{t('perfil.origen')}</p>
      <Link className="enlace" to="/">
        {t('noEncontrada.volver')}
      </Link>
    </div>
  )
}

const VISTAS = ['equipos', 'rasgos'] as const
type Vista = (typeof VISTAS)[number]
const esVista = (v: string | null): v is Vista => v === 'equipos' || v === 'rasgos'

function AvisoPartida({ partida }: { partida: Partida }) {
  const { t } = useIdioma()
  if (partida.remake) return <p className="aviso">{t('detalle.explicacion.REMAKE')}</p>
  if (!partida.cola.evaluable) return <p className="aviso">{t('detalle.explicacion.COLA_NO_EVALUABLE')}</p>
  if (partida.marcada)
    return (
      <p className="aviso aviso--alerta">
        <span className="marca" aria-hidden="true">
          !
        </span>
        {t('partida.marcadaExplicacion')}
      </p>
    )
  return null
}

function TarjetaJugador({ participante: p, partida }: { participante: Participante; partida: Partida }) {
  const { t, idioma } = useIdioma()
  return (
    <Tarjeta className="jugador" aria-labelledby="titulo-jugador">
      <div className="jugador__cabecera">
        {/* El retrato va fuera del h2: el nombre de la región sigue siendo solo el Riot ID. */}
        <div className="jugador__quien">
          <RetratoCampeon id={p.campeonId} tamano={32} />
          <h2 id="titulo-jugador" className="jugador__nombre">
            {p.nombre}
            <span className="perfil__etiqueta">#{p.etiqueta}</span>
          </h2>
        </div>
        {p.estado === 'EVALUADA' && p.nota !== null && p.puesto !== null && (
          <div className="jugador__calificacion">
            <span className="jugador__nota">
              <span className="solo-lector">{t('partida.nota')} </span>
              {formatoNota(p.nota, idioma)}
            </span>
            <span className="calificacion__puesto">
              {t('detalle.puestoDe').replace('{puesto}', String(p.puesto)).replace('{total}', String(partida.participantes.length))}
            </span>
          </div>
        )}
      </div>
      {p.estado === 'EVALUADA' && p.desglose.length > 0 ? (
        <>
          <h3 className="jugador__subtitulo">{t('desglose.titulo')}</h3>
          <p className="detalle__ayuda">{t('desglose.ayuda')}</p>
          <Desglose metricas={p.desglose} />
        </>
      ) : (
        <p className="detalle__ayuda">{t(`detalle.explicacion.${p.estado}` as Clave)}</p>
      )}
      <section className="jugador__estilo" aria-labelledby="titulo-estilo">
        <h3 id="titulo-estilo" className="jugador__subtitulo">
          {t('rasgos.titulo')}
        </h3>
        <RasgosEstilo rasgos={p.rasgos ?? SIN_DATOS} />
      </section>
    </Tarjeta>
  )
}

/** Una API anterior a KAN-31 no manda rasgos: se ven como datos insuficientes. */
const SIN_DATOS: Rasgos = { estado: 'SIN_DATOS', fortalezas: [], puntosDebiles: [] }

function mismoJugador(p: Participante, nombre: string, etiqueta: string): boolean {
  const igual = (a: string, b: string) => a.localeCompare(b, undefined, { sensitivity: 'accent' }) === 0
  return igual(p.nombre, nombre) && igual(p.etiqueta, etiqueta)
}
