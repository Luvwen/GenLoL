import { useId, useState, type MouseEvent } from 'react'
import { Link } from 'react-router'
import type { PartidaResumen, ParticipanteResumen } from '../api/perfiles'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { formatoDuracion, formatoFecha, formatoNota, formatoNumero, formatoPorcentaje } from '../formato'
import { claseNivel, decoracionPartida, nivelDeNota, type Decoracion } from '../niveles'
import type { RiotId } from '../riotId'
import { Campeon, RetratoCampeon } from './Campeon'
import { DetalleDesplegado } from './DetalleDesplegado'
import { IconoRecurso } from './Recursos'
import type { CodigoRegion } from '../regiones'
import { ROLES } from '../roles'
import { rutaPersonaje } from '../rutas'

const SLOTS = 7

/** Clases de la decoración por Nota (KAN-59): listas cerradas, sin estilos inline (CSP). */
const CLASE_DECORACION: Record<NonNullable<Decoracion> | 'ninguna', string> = {
  glow: ' historial__item--glow',
  excelencia: ' borde-excelencia',
  ninguna: '',
}

/**
 * Fila del historial v2 (KAN-48): resultado y cola; campeón, nivel, hechizos, runas e ítems; KDA,
 * CS/min, KP y daño; Nota y Puesto destacados; y los 10 jugadores con los duos marcados. Nunca el
 * Desglose (eso está en el detalle). En Partidas viejas, lo que falta queda como espacio vacío.
 * Un click en la cabecera despliega el detalle debajo (KAN-68); pueden quedar varias abiertas.
 * Decoración (KAN-59): fondo teñido por resultado, glow dorado con Nota > 8 y borde de excelencia con
 * 9,5 o más; los 10 jugadores se ven solo en escritorio.
 */
export function FilaPartida({
  partida,
  jugador,
  region,
}: {
  partida: PartidaResumen
  jugador?: RiotId
  /** Con región y jugador, la fila suma el enlace a sus rasgos con ese personaje (KAN-34). */
  region?: CodigoRegion
}) {
  const { t, idioma } = useIdioma()
  const id = useId()
  const [abierta, setAbierta] = useState(false)
  // Una vez abierta, el detalle queda montado (oculto al cerrar): no se vuelve a pedir.
  const [montada, setMontada] = useState(false)
  /*
   * El click se atiende en toda la cabecera y no con una capa encima, que taparía los tooltips de los
   * íconos. Teclado y lectores usan la flecha: su Enter o Espacio llega acá como click.
   */
  const alternar = (e: MouseEvent<HTMLDivElement>) => {
    if ((e.target as Element).closest('a')) return
    setMontada(true)
    setAbierta(!abierta)
  }
  const resultado = partida.estado === 'REMAKE' ? 'remake' : partida.gano ? 'victoria' : 'derrota'
  const items = Array.from({ length: SLOTS }, (_, i) => partida.items?.[i] ?? null)
  const rol = partida.rol && ROLES.has(partida.rol) ? t(`rol.${partida.rol}` as Clave) : null
  const decoracion = decoracionPartida(partida.nota, partida.estado === 'ABANDONO')
  return (
    <li className={`historial__item historial__item--${resultado}${CLASE_DECORACION[decoracion ?? 'ninguna']}`}>
      <div className="historial__cabecera" onClick={alternar}>
        <div className="fila-partida">
          <div id={`${id}-juego`} className="fila-partida__juego">
            <span className="fila-partida__resultado">{t(`partida.${resultado}`)}</span>
            <span className="fila-partida__cola">{partida.cola.nombre}</span>
            <span className="fila-partida__meta fila-partida__fecha">
              <time dateTime={partida.inicio}>{formatoFecha(partida.inicio, idioma)}</time>
            </span>
            <span className="fila-partida__meta fila-partida__duracion">
              {formatoDuracion(partida.duracionSegundos)}
              {rol && <> · {rol}</>}
            </span>
          </div>

          <div className="fila-partida__build">
            <span className="fila-partida__retrato">
              <RetratoCampeon id={partida.campeonId} tamano={48} />
              {partida.nivelCampeon != null && (
                <span className="fila-partida__nivel">
                  <span className="solo-lector">{t('partida.nivel')} </span>
                  {partida.nivelCampeon}
                </span>
              )}
            </span>
            <span className="fila-partida__pila">
              <IconoRecurso tipo="hechizos" id={partida.hechizo1} />
              <IconoRecurso tipo="hechizos" id={partida.hechizo2} />
            </span>
            <span className="fila-partida__pila">
              <IconoRecurso tipo="runas" id={partida.runaPrincipal} />
              <IconoRecurso tipo="runas" id={partida.estiloSecundario} />
            </span>
            <span className="fila-partida__items" aria-label={t('partida.items')} role="group">
              {items.map((id, slot) => (
                <IconoRecurso key={slot} tipo="items" id={id} />
              ))}
            </span>
          </div>

          {/* Dos grupos (KAN-104): K/D/A, Ratio y KP; CS/min y Daño. Con el historial ancho cada grupo es una
              columna propia; más angosto se intercalan con `order` y se ven como antes. */}
          <div className="fila-partida__metricas">
            <dl className="fila-partida__grupo">
              <div className="fila-partida__kda">
                <dt className="solo-lector">{t('partida.kda')}</dt>
                <dd>
                  {partida.asesinatos} / {partida.muertes} / {partida.asistencias}
                </dd>
              </div>
              <Metrica clase="ratio" etiqueta={t('partida.ratio')} valor={formatoNumero(ratio(partida), idioma, 2)} />
              <Metrica clase="kp" etiqueta={t('partida.kp')} valor={partida.kp == null ? null : formatoPorcentaje(partida.kp / 100, idioma)} />
            </dl>
            <dl className="fila-partida__grupo fila-partida__grupo--secundario">
              <Metrica clase="cs" etiqueta={t('partida.csMin')} valor={partida.csPorMinuto == null ? null : formatoNumero(partida.csPorMinuto, idioma, 1)} />
              <Metrica clase="dano" etiqueta={t('partida.dano')} valor={partida.dano == null ? null : formatoNumero(partida.dano, idioma)} />
            </dl>
          </div>

          <div className="fila-partida__nota">
            <Calificacion partida={partida} />
            {partida.marcada && (
              <span className="marca" title={t('partida.marcadaExplicacion')}>
                <span aria-hidden="true">!</span>
                <span className="solo-lector">{t('partida.marcadaExplicacion')}</span>
              </span>
            )}
          </div>
        </div>

        <Equipos participantes={partida.participantes ?? []} jugador={jugador} />

        {/* Navega a los rasgos: no despliega la fila. */}
        {jugador && region && (
          <Link to={rutaPersonaje(region, jugador, partida.campeonId)} className="historial__personaje">
            {t('personaje.enlace')} <Campeon id={partida.campeonId} />
          </Link>
        )}

        <button
          type="button"
          id={`${id}-flecha`}
          className="historial__flecha"
          aria-label={t('partida.detalle')}
          aria-labelledby={`${id}-flecha ${id}-juego`}
          aria-expanded={abierta}
          aria-controls={`${id}-detalle`}
        >
          <svg viewBox="0 0 20 20" width="20" height="20" aria-hidden="true" focusable="false">
            <path d="m5 7.5 5 5 5-5" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        </button>
      </div>

      <div id={`${id}-detalle`} className="historial__detalle" hidden={!abierta}>
        {montada && <DetalleDesplegado id={partida.id} jugador={jugador} />}
      </div>
    </li>
  )
}

/** KDA como cociente; con 0 muertes se divide por 1, como hace el cliente del juego. */
const ratio = (p: PartidaResumen) => (p.asesinatos + p.asistencias) / Math.max(1, p.muertes)

function Metrica({ clase, etiqueta, valor }: { clase: 'ratio' | 'kp' | 'cs' | 'dano'; etiqueta: string; valor: string | null }) {
  return (
    <div className={`fila-partida__metrica fila-partida__metrica--${clase}`}>
      <dt>{etiqueta}</dt>
      <dd>{valor ?? '–'}</dd>
    </div>
  )
}

/**
 * Los dos equipos como retratos (KAN-59, solo en escritorio): el nombre va en el texto alternativo y
 * el tooltip. El duo probable lleva anillo punteado y "(duo probable)" en el texto: no solo color.
 */
function Equipos({ participantes, jugador }: { participantes: ParticipanteResumen[]; jugador?: RiotId }) {
  const { t } = useIdioma()
  if (participantes.length === 0) return <div className="equipos-mini equipos-mini--vacio" aria-hidden="true" />
  const equipos = [...new Set(participantes.map((p) => p.equipo))].sort((a, b) => a - b).slice(0, 2)
  return (
    <div className="equipos-mini" role="group" aria-label={t('partida.jugadores')}>
      {equipos.map((equipo) => (
        <ul key={equipo} className="equipos-mini__equipo" aria-label={t(equipo === 100 ? 'partida.equipoAzul' : 'partida.equipoRojo')}>
          {participantes
            .filter((p) => p.equipo === equipo)
            .slice(0, 5)
            .map((p, i) => {
              const esJugador = jugador !== undefined && p.nombre === jugador.nombre && p.etiqueta === jugador.etiqueta
              const detalle = `${p.nombre}#${p.etiqueta}${p.duo ? ` (${t('partida.duo')})` : ''}`
              return (
                <li key={i} className={`mini${p.duo ? ' mini--duo' : ''}${esJugador ? ' mini--jugador' : ''}`}>
                  <RetratoCampeon id={p.campeonId} tamano={18} detalle={detalle} />
                </li>
              )
            })}
        </ul>
      ))}
    </div>
  )
}

/** Puesto 1 lleva glow dorado. */
const clasePuesto = (puesto: number) =>
  puesto === 1 ? 'calificacion__puesto calificacion__puesto--primero glow-dorado' : 'calificacion__puesto'

function Calificacion({ partida }: { partida: PartidaResumen }) {
  const { t, idioma } = useIdioma()
  switch (partida.estado) {
    case 'EVALUADA':
      return partida.nota !== null && partida.puesto !== null ? (
        <span className="calificacion">
          <span className={`calificacion__nota ${claseNivel(nivelDeNota(partida.nota))}`}>
            <span className="solo-lector">{t('partida.nota')} </span>
            {formatoNota(partida.nota, idioma)}
          </span>
          <span className={clasePuesto(partida.puesto)}>{t('partida.puesto').replace('{puesto}', String(partida.puesto))}</span>
        </span>
      ) : (
        <span className="etiqueta">{t('partida.calculando')}</span>
      )
    case 'ABANDONO':
      // Sin Nota, pero con Puesto: queda último.
      return (
        <span className="calificacion">
          <span className="etiqueta etiqueta--peligro">{t('partida.abandono')}</span>
          {partida.puesto !== null && (
            <span className={clasePuesto(partida.puesto)}>{t('partida.puesto').replace('{puesto}', String(partida.puesto))}</span>
          )}
        </span>
      )
    case 'REMAKE':
      return <span className="etiqueta">{t('partida.remake')}</span>
    case 'COLA_NO_EVALUABLE':
      return <span className="etiqueta">{t('partida.sinNota')}</span>
    case 'PENDIENTE':
      return <span className="etiqueta">{t('partida.calculando')}</span>
  }
}
