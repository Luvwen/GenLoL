import { useEffect, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router'
import { ApiError } from '../api/cliente'
import { ID_PARTIDA, obtenerPartida, type Participante, type Partida, type Rasgos } from '../api/partidas'
import { Campeon } from '../componentes/Campeon'
import { Desglose } from '../componentes/Desglose'
import { RasgosEstilo } from '../componentes/RasgosEstilo'
import { Cargando, ErrorEstado } from '../componentes/Estados'
import { Tarjeta } from '../componentes/Tarjeta'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { formatoDuracion, formatoFecha, formatoNota, formatoNumero } from '../formato'
import { riotIdDeRuta, riotIdEnRuta } from '../riotId'
import { NoEncontrada } from './NoEncontrada'

/** Detalle de una Partida con los 10 Participantes y el Desglose del consultado (KAN-24). */
export function DetallePartida() {
  const { id } = useParams()
  if (!id || !ID_PARTIDA.test(id)) return <NoEncontrada />
  return <PantallaPartida key={id} id={id} />
}

type Carga = { tipo: 'cargando' } | { tipo: 'listo'; partida: Partida } | { tipo: 'noEncontrada' } | { tipo: 'error' }

function PantallaPartida({ id }: { id: string }) {
  const { t, idioma } = useIdioma()
  const [parametros, setParametros] = useSearchParams()
  const [carga, setCarga] = useState<Carga>({ tipo: 'cargando' })
  const [reintentos, setReintentos] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    obtenerPartida(id, controller.signal).then(
      (partida) => setCarga({ tipo: 'listo', partida }),
      (e: unknown) => {
        if (controller.signal.aborted) return
        setCarga(e instanceof ApiError && e.codigo === 'PARTIDA_NO_ENCONTRADA' ? { tipo: 'noEncontrada' } : { tipo: 'error' })
      },
    )
    return () => controller.abort()
  }, [id, reintentos])

  if (carga.tipo === 'cargando') return <Cargando />
  if (carga.tipo === 'noEncontrada') return <NoEncontrada />
  if (carga.tipo === 'error')
    return (
      <ErrorEstado
        onReintentar={() => {
          setCarga({ tipo: 'cargando' })
          setReintentos((n) => n + 1)
        }}
      />
    )

  const { partida } = carga
  const buscado = riotIdDeRuta(parametros.get('jugador') ?? '')
  const consultado = buscado
    ? partida.participantes.find((p) => mismoJugador(p, buscado.nombre, buscado.etiqueta))
    : undefined
  const elegir = (p: Participante) =>
    setParametros({ jugador: riotIdEnRuta({ nombre: p.nombre, etiqueta: p.etiqueta }) }, { replace: true })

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

      {consultado && <TarjetaJugador participante={consultado} partida={partida} />}
      {buscado && !consultado && <p className="aviso">{t('detalle.jugadorAusente')}</p>}

      <section aria-labelledby="titulo-participantes">
        <h2 id="titulo-participantes" className="detalle__subtitulo">
          {t('detalle.participantes')}
        </h2>
        <p className="detalle__ayuda">{t('detalle.ayudaTabla')}</p>
        <table className="participantes">
          <thead>
            <tr>
              <th scope="col">{t('detalle.puesto')}</th>
              <th scope="col">{t('detalle.jugador')}</th>
              <th scope="col">{t('partida.kda')}</th>
              <th scope="col" className="participantes__opcional">
                {t('detalle.cs')}
              </th>
              <th scope="col" className="participantes__opcional">
                {t('detalle.oro')}
              </th>
              <th scope="col" className="participantes__nota">
                {t('partida.nota')}
              </th>
            </tr>
          </thead>
          <tbody>
            {/* Orden del servidor, sin reordenar: el índice es una key estable (los nombres pueden repetirse). */}
            {partida.participantes.map((p, i) => {
              const esConsultado = p === consultado
              return (
                <tr key={i} className={esConsultado ? 'participantes__fila--actual' : undefined}>
                  <td className="participantes__puesto">{p.puesto ?? '—'}</td>
                  <th scope="row" className="participantes__jugador">
                    <span className={`equipo equipo--${p.equipo === 100 ? 'azul' : 'rojo'}`} aria-hidden="true" />
                    <span className="solo-lector">{t(p.equipo === 100 ? 'detalle.equipoAzul' : 'detalle.equipoRojo')}: </span>
                    <button
                      type="button"
                      className="participantes__nombre"
                      aria-pressed={esConsultado}
                      onClick={() => elegir(p)}
                    >
                      {p.nombre}
                      <span className="participantes__etiqueta">#{p.etiqueta}</span>
                    </button>
                    <span className="participantes__campeon">
                      <Campeon id={p.campeonId} />
                    </span>
                  </th>
                  <td className="participantes__kda">
                    {p.asesinatos}/{p.muertes}/{p.asistencias}
                  </td>
                  <td className="participantes__opcional">{formatoNumero(p.cs, idioma)}</td>
                  <td className="participantes__opcional">{formatoNumero(p.oro, idioma)}</td>
                  <td className="participantes__nota">
                    <NotaCorta participante={p} />
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </section>

      <p className="perfil__origen">{t('perfil.origen')}</p>
      <Link className="enlace" to="/">
        {t('noEncontrada.volver')}
      </Link>
    </div>
  )
}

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
        <h2 id="titulo-jugador" className="jugador__nombre">
          {p.nombre}
          <span className="perfil__etiqueta">#{p.etiqueta}</span>
        </h2>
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

function NotaCorta({ participante: p }: { participante: Participante }) {
  const { t, idioma } = useIdioma()
  if (p.estado === 'EVALUADA' && p.nota !== null) return <>{formatoNota(p.nota, idioma)}</>
  if (p.estado === 'ABANDONO') return <span className="etiqueta etiqueta--peligro">{t('partida.abandono')}</span>
  if (p.estado === 'PENDIENTE') return <span className="etiqueta">{t('partida.calculando')}</span>
  return <span className="etiqueta">{t('partida.sinNota')}</span>
}

function mismoJugador(p: Participante, nombre: string, etiqueta: string): boolean {
  const igual = (a: string, b: string) => a.localeCompare(b, undefined, { sensitivity: 'accent' }) === 0
  return igual(p.nombre, nombre) && igual(p.etiqueta, etiqueta)
}
