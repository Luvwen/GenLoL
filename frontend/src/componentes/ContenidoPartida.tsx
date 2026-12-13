import { useId } from 'react'
import type { Participante, Partida, Rasgos } from '../api/partidas'
import { equiposDe, VISTAS, type Vista } from '../detalle'
import { formatoNota } from '../formato'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { RetratoCampeon } from './Campeon'
import { Desglose } from './Desglose'
import { EquipoPartida } from './EquipoPartida'
import { Vacio } from './Estados'
import { Pestanas } from './Pestanas'
import { RasgosEstilo } from './RasgosEstilo'
import { Tarjeta } from './Tarjeta'

/**
 * Contenido de una Partida (KAN-68): avisos, pestaña Resumen (los dos equipos) y pestaña de Nota y
 * rasgos de cualquier Participante. Lo usan la página de la Partida, que guarda vista y elegido en la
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
}) {
  const { t } = useIdioma()
  const id = useId()
  const idPanel = `${id}-panel`
  const idPestana = (v: Vista) => `${id}-vista-${v}`
  const { participantes } = partida
  // Sin jugador elegido, la pestaña de rasgos muestra al primero por Puesto.
  const enRasgos = elegido ?? participantes[0]
  const equipos = equiposDe(partida)
  const maximoDano = Math.max(0, ...participantes.map((p) => (Number.isFinite(p.danoCampeones) ? p.danoCampeones : 0)))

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
      />

      <div id={idPanel} role="tabpanel" aria-labelledby={idPestana(vista)} className="detalle__panel">
        {vista === 'equipos' ? (
          participantes.length === 0 ? (
            <Vacio texto={t('detalle.sinParticipantes')} />
          ) : (
            <>
              <p className="detalle__ayuda">{t('detalle.ayudaEquipos')}</p>
              <div className="equipos-partida">
                {equipos.map((e) => (
                  <EquipoPartida
                    key={e.equipo}
                    equipo={e}
                    participantes={participantes.filter((p) => p.equipo === e.equipo)}
                    maximoDano={maximoDano}
                    elegido={elegido}
                    nivel={nivel}
                    onElegir={elegir}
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
                value={participantes.indexOf(enRasgos)}
                onChange={(e) => onCambio('rasgos', participantes[Number(e.target.value)])}
              >
                {equipos.map((e) => (
                  <optgroup key={e.equipo} label={t(e.equipo === 100 ? 'detalle.equipoAzul' : 'detalle.equipoRojo')}>
                    {participantes.map((p, i) =>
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
            <TarjetaJugador participante={enRasgos} partida={partida} nivel={nivel} />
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
  const Titulo = `h${nivel}` as const
  const rol = nivel === 3 ? 'group' : undefined
  const Subtitulo = nivel === 2 ? 'h3' : 'h4'
  return (
    <Tarjeta className="jugador" role={rol} aria-labelledby={`${id}-jugador`}>
      <div className="jugador__cabecera">
        {/* El retrato va fuera del título: el nombre de la región sigue siendo solo el Riot ID. */}
        <div className="jugador__quien">
          <RetratoCampeon id={p.campeonId} tamano={32} />
          <Titulo id={`${id}-jugador`} className="jugador__nombre">
            {p.nombre}
            <span className="perfil__etiqueta">#{p.etiqueta}</span>
          </Titulo>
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
          <Subtitulo className="jugador__subtitulo">{t('desglose.titulo')}</Subtitulo>
          <p className="detalle__ayuda">{t('desglose.ayuda')}</p>
          <Desglose metricas={p.desglose} />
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
