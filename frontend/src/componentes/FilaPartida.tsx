import { Link } from 'react-router'
import type { PartidaResumen } from '../api/perfiles'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { formatoDuracion, formatoFecha, formatoNota } from '../formato'
import type { RiotId } from '../riotId'
import { Campeon } from './Campeon'
import type { CodigoRegion } from '../regiones'
import { rutaPartida, rutaPersonaje } from '../rutas'

const ROLES = new Set(['TOP', 'JUNGLE', 'MIDDLE', 'BOTTOM', 'UTILITY'])

/** Fila del historial: solo Nota y Puesto, nunca el Desglose (eso está en el detalle). */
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
  const resultado = partida.estado === 'REMAKE' ? 'remake' : partida.gano ? 'victoria' : 'derrota'
  return (
    <li className="historial__item">
      <Link to={rutaPartida(partida.id, jugador)} className={`fila-partida fila-partida--${resultado}`}>
        <div className="fila-partida__juego">
          <span className="fila-partida__resultado">{t(`partida.${resultado}`)}</span>
          <span className="fila-partida__cola">{partida.cola.nombre}</span>
          <span className="fila-partida__meta">
            <time dateTime={partida.inicio}>{formatoFecha(partida.inicio, idioma)}</time> · {formatoDuracion(partida.duracionSegundos)}
          </span>
        </div>
        <div className="fila-partida__jugador">
          <span>
            <Campeon id={partida.campeonId} />
            {partida.rol && ROLES.has(partida.rol) && <> · {t(`rol.${partida.rol}` as Clave)}</>}
          </span>
          <span className="fila-partida__kda">
            <span className="solo-lector">{t('partida.kda')} </span>
            {partida.asesinatos} / {partida.muertes} / {partida.asistencias}
          </span>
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
      </Link>
      {/* Enlace aparte (no dentro del de la fila: un enlace no puede contener otro). */}
      {jugador && region && (
        <Link to={rutaPersonaje(region, jugador, partida.campeonId)} className="historial__personaje">
          {t('personaje.enlace')} <Campeon id={partida.campeonId} />
        </Link>
      )}
    </li>
  )
}

function Calificacion({ partida }: { partida: PartidaResumen }) {
  const { t, idioma } = useIdioma()
  switch (partida.estado) {
    case 'EVALUADA':
      return partida.nota !== null && partida.puesto !== null ? (
        <span className="calificacion">
          <span className="calificacion__nota">
            <span className="solo-lector">{t('partida.nota')} </span>
            {formatoNota(partida.nota, idioma)}
          </span>
          <span className="calificacion__puesto">{t('partida.puesto').replace('{puesto}', String(partida.puesto))}</span>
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
            <span className="calificacion__puesto">{t('partida.puesto').replace('{puesto}', String(partida.puesto))}</span>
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
