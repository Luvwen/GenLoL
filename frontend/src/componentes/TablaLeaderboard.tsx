import { Link } from 'react-router'
import type { ColaApex, JugadorLeaderboard } from '../api/leaderboard'
import { useIdioma } from '../i18n/idioma'
import { esIdCampeon } from '../idCampeon'
import { ROLES } from '../roles'
import { esRegion } from '../regiones'
import { rutaPerfil } from '../rutas'
import { RetratoCampeon } from './Campeon'
import { IconoInvocador } from './IconoInvocador'
import { IconoRol } from './IconoRol'

const SIN_DATO = '—'

function CeldaCola({ cola }: { cola: ColaApex | null }) {
  const { t } = useIdioma()
  if (!cola) return <>{SIN_DATO}</>
  return (
    <>
      <span className="tabla-leaderboard__lp">
        {t('leaderboard.lp').replace('{tier}', cola.tier).replace('{lp}', String(cola.ligaPuntos))}
      </span>
      <span className="tabla-leaderboard__record">
        {t('leaderboard.record')
          .replace('{victorias}', String(cola.victorias))
          .replace('{derrotas}', String(cola.derrotas))
          .replace('{winrate}', String(cola.winrate))}
      </span>
    </>
  )
}

function Invocador({ jugador }: { jugador: JugadorLeaderboard }) {
  const { t } = useIdioma()
  const nombre = jugador.nombreJuego?.trim()
  const etiqueta = jugador.etiqueta?.trim()
  const region = jugador.region.toLowerCase()
  if (!nombre || !etiqueta) {
    return (
      <span className="tabla-leaderboard__invocador">
        <IconoInvocador iconoId={jugador.iconoId} nombre="?" />
        <span className="tabla-leaderboard__nombre tabla-leaderboard__nombre--vacio">{t('leaderboard.sinIdentificar')}</span>
      </span>
    )
  }
  const riotId = `${nombre}#${etiqueta}`
  const contenido = (
    <>
      <IconoInvocador iconoId={jugador.iconoId} nombre={nombre} />
      <span className="tabla-leaderboard__nombre" title={riotId}>
        {riotId}
      </span>
    </>
  )
  return esRegion(region) ? (
    <Link className="tabla-leaderboard__invocador enlace" to={rutaPerfil(region, { nombre, etiqueta })}>
      {contenido}
    </Link>
  ) : (
    <span className="tabla-leaderboard__invocador">{contenido}</span>
  )
}

/** Hasta 3 ids numéricos válidos (el servidor ya manda el top 3; lo demás se descarta). */
const idsCampeon = (valores: string[]) =>
  valores
    .filter(esIdCampeon)
    .slice(0, 3)
    .map(Number)

function CeldaRoles({ roles }: { roles: string[] }) {
  const validos = [...new Set(roles.filter((r) => ROLES.has(r)))]
  if (validos.length === 0) return <>{SIN_DATO}</>
  return (
    <span className="tabla-leaderboard__iconos">
      {validos.map((r) => (
        <IconoRol key={r} rol={r} />
      ))}
    </span>
  )
}

function CeldaCampeones({ campeones }: { campeones: string[] }) {
  const ids = idsCampeon(campeones)
  if (ids.length === 0) return <>{SIN_DATO}</>
  return (
    <span className="tabla-leaderboard__iconos">
      {ids.map((id) => (
        <RetratoCampeon key={id} id={id} tamano={32} />
      ))}
    </span>
  )
}

export function TablaLeaderboard({ jugadores }: { jugadores: JugadorLeaderboard[] }) {
  const { t } = useIdioma()
  return (
    <div className="tabla-leaderboard__contenedor">
      <table className="tabla-leaderboard">
        <caption className="solo-lector">{t('leaderboard.tabla')}</caption>
        <thead>
          <tr>
            <th scope="col">{t('leaderboard.col.rank')}</th>
            <th scope="col">{t('leaderboard.col.invocador')}</th>
            <th scope="col">{t('leaderboard.col.roles')}</th>
            <th scope="col">{t('leaderboard.col.solo')}</th>
            <th scope="col">{t('leaderboard.col.flex')}</th>
            <th scope="col">{t('leaderboard.col.campeones')}</th>
          </tr>
        </thead>
        <tbody>
          {jugadores.map((j) => (
            <tr key={`${j.region}-${j.rank}`}>
              <td className="tabla-leaderboard__rank">{j.rank}</td>
              <td>
                <Invocador jugador={j} />
              </td>
              <td>
                <CeldaRoles roles={j.roles} />
              </td>
              <td>
                <CeldaCola cola={j.solo} />
              </td>
              <td>
                <CeldaCola cola={j.flex} />
              </td>
              <td>
                <CeldaCampeones campeones={j.campeones} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
