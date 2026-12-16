import { Fragment, useId, type ReactNode } from 'react'
import type { Participante, Partida, Rasgos } from '../api/partidas'
import { equiposDe, VISTAS, type Vista } from '../detalle'
import { formatoNota } from '../formato'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { BuildPartida } from './BuildPartida'
import { DesgloseVsTier } from './Desglose'
import { EquipoPartida, regionDePartida } from './EquipoPartida'
import { Vacio } from './Estados'
import { Pestanas } from './Pestanas'
import { QuienJugador } from './QuienJugador'
import { useRangos, type CargarRangos } from './Rangos'
import { RasgosEstilo } from './RasgosEstilo'
import { SelectorPersonaje } from './SelectorPersonaje'
import { Tarjeta } from './Tarjeta'
import { TotalesEquipos } from './TotalesEquipos'

/**
 * Contenido de una Partida (KAN-68): avisos y pestañas Resumen (los dos equipos), Nota y rasgos, y
 * Build (KAN-70) de cualquier Participante. Lo usan la página de la Partida, que guarda vista y elegido en la
 * URL, y la fila desplegada del historial, que los guarda en su estado. Los ids salen de useId: puede
 * haber varias Partidas abiertas en la misma pantalla. Necesita un ProveedorRecursos por encima.
 */
export function ContenidoPartida({
  partida,
  vista,
  elegido,
  ausente = false,
  nivel = 2,
  onCambio,
  cargarRangos,
  enlace,
}: {
  partida: Partida
  vista: Vista
  elegido: Participante | undefined
  /** Se buscó un jugador que no está en la Partida. */
  ausente?: boolean
  /**
   * Nivel de los títulos: 2 en la página de la Partida, 3 dentro de una fila del historial. En la fila
   * las secciones son grupos y no regiones, que con varias Partidas abiertas repetirían su nombre.
   */
  nivel?: 2 | 3
  onCambio: (vista: Vista, elegido: Participante | undefined) => void
  /** Pide los rangos de los 10 jugadores; se inyecta en los tests. */
  cargarRangos?: CargarRangos
  /** Enlace que va en la barra de pestañas, después de ellas (KAN-84). */
  enlace?: ReactNode
}) {
  const { t } = useIdioma()
  const id = useId()
  const idPanel = `${id}-panel`
  const idPestana = (v: Vista) => `${id}-vista-${v}`
  const { participantes } = partida
  // Sin jugador elegido, Nota y rasgos y Build muestran al primero por Puesto.
  const mostrado = elegido ?? participantes[0]
  const equipos = equiposDe(partida)
  const maximoDano = Math.max(0, ...participantes.map((p) => (Number.isFinite(p.danoCampeones) ? p.danoCampeones : 0)))
  const maximoRecibido = Math.max(0, ...participantes.map((p) => (p.danoRecibido != null && Number.isFinite(p.danoRecibido) ? p.danoRecibido : 0)))
  // Ganador arriba y perdedor abajo; sin ganador (Remake) queda el orden de siempre.
  const equiposOrdenados = equipos.toSorted((a, b) => Number(b.gano) - Number(a.gano))
  const region = regionDePartida(partida.id)
  // Los rangos se piden al abrir la pestaña Equipos, no al montar el detalle, y quedan acá al cambiar de pestaña.
  const rangos = useRangos(partida.id, vista === 'equipos' && participantes.length > 0, cargarRangos)

  // El nombre elegido desaparece con la pestaña Resumen: el foco pasa a la pestaña que se abre.
  const elegir = (p: Participante) => {
    onCambio('rasgos', p)
    document.getElementById(idPestana('rasgos'))?.focus()
  }

  return (
    <>
      <AvisoPartida partida={partida} />
      {ausente && <p className="aviso">{t('detalle.jugadorAusente')}</p>}

      <Pestanas
        etiqueta={t('detalle.vistas')}
        pestanas={VISTAS.map((v) => ({ id: idPestana(v), texto: t(`detalle.vista.${v}`) }))}
        activa={VISTAS.indexOf(vista)}
        onCambio={(i) => onCambio(VISTAS[i], elegido)}
        idPanel={idPanel}
        extra={enlace}
      />

      <div id={idPanel} role="tabpanel" aria-labelledby={idPestana(vista)} className="detalle__panel">
        {vista === 'equipos' ? (
          participantes.length === 0 ? (
            <Vacio texto={t('detalle.sinParticipantes')} />
          ) : (
            <>
              <p className="detalle__ayuda">{t('detalle.ayudaEquipos')}</p>
              <div className="equipos-partida">
                {equiposOrdenados.map((e, i) => (
                  <Fragment key={e.equipo}>
                    {i === 1 && <TotalesEquipos arriba={equiposOrdenados[0]} abajo={e} participantes={participantes} />}
                    <EquipoPartida
                      equipo={e}
                      participantes={participantes.filter((p) => p.equipo === e.equipo)}
                      maximoDano={maximoDano}
                      maximoRecibido={maximoRecibido}
                      duracionSegundos={partida.duracionSegundos}
                      region={region}
                      rangos={rangos}
                      elegido={elegido}
                      nivel={nivel}
                      onElegir={elegir}
                    />
                  </Fragment>
                ))}
              </div>
            </>
          )
        ) : mostrado ? (
          <>
            <SelectorPersonaje
              equipos={equipos}
              participantes={participantes}
              elegido={mostrado}
              onElegir={(p) => onCambio(vista, p)}
            />
            {vista === 'build' ? (
              <div className="detalle__build">
                <BuildPartida participante={mostrado} nivel={nivel} />
              </div>
            ) : (
              <div className="detalle__rasgos">
                <TarjetaJugador participante={mostrado} partida={partida} nivel={nivel} />
              </div>
            )}
          </>
        ) : (
          <Vacio texto={t('detalle.sinParticipantes')} />
        )}
      </div>
    </>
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

function TarjetaJugador({ participante: p, partida, nivel }: { participante: Participante; partida: Partida; nivel: 2 | 3 }) {
  const { t, idioma } = useIdioma()
  const id = useId()
  const rol = nivel === 3 ? 'group' : undefined
  const Subtitulo = nivel === 2 ? 'h3' : 'h4'
  return (
    <Tarjeta className="jugador" role={rol} aria-labelledby={`${id}-jugador`}>
      <div className="jugador__cabecera">
        <QuienJugador participante={p} id={`${id}-jugador`} nivel={nivel} />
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
          <Subtitulo className="jugador__subtitulo">{t('desglose.titulo')}</Subtitulo>
          <p className="detalle__ayuda">{t('desglose.ayudaTier')}</p>
          <DesgloseVsTier metricas={p.desglose} benchmark={p.benchmark} rol={p.rol ?? ''} />
        </>
      ) : (
        <p className="detalle__ayuda">{t(`detalle.explicacion.${p.estado}` as Clave)}</p>
      )}
      <section className="jugador__estilo" role={rol} aria-labelledby={`${id}-estilo`}>
        <Subtitulo id={`${id}-estilo`} className="jugador__subtitulo">
          {t('rasgos.titulo')}
        </Subtitulo>
        <RasgosEstilo rasgos={p.rasgos ?? SIN_DATOS} nivel={nivel === 2 ? 4 : 5} />
      </section>
    </Tarjeta>
  )
}

/** Una API anterior a KAN-31 no manda rasgos: se ven como datos insuficientes. */
const SIN_DATOS: Rasgos = { estado: 'SIN_DATOS', fortalezas: [], puntosDebiles: [] }
