import { COLAS_RANGO, type ColaRango, type Perfil, type Rango } from '../api/perfiles'
import { formatoPorcentaje } from '../formato'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { claseNivel, nivelDeWinrate } from '../niveles'
import { partesRango } from './InsigniaRango'

/** Nombre de cada cola con rango; lo comparte la columna lateral. */
export const NOMBRE_COLA: Record<ColaRango, Clave> = { 420: 'cola.soloDuo', 440: 'cola.flex' }

const numero = (v: unknown): number | null => (typeof v === 'number' && Number.isInteger(v) && v >= 0 ? v : null)

/** Emblema del pack oficial de Riot (public/emblemas, ver LICENCIA-EMBLEMAS.md). La ruta sale del mapa cerrado de tiers. */
const urlEmblema = (clave: string) => `${import.meta.env.BASE_URL}emblemas/${clave}.webp`

/**
 * Tarjeta de rango de la columna lateral (KAN-56): una fila por cola con emblema, tier y división
 * con LP debajo, y V/D con el % de victorias debajo, coloreado con la escala de KAN-55. Sin título
 * visible: el nombre de cada cola va en su fila.
 */
export function TarjetaRango({ perfil }: { perfil: Perfil }) {
  const { t } = useIdioma()
  return (
    <section className="tarjeta lateral__bloque" aria-label={t('lateral.rangos')}>
      <ul className="tarjeta-rango">
        {COLAS_RANGO.map((cola) => (
          <FilaRango key={cola} cola={cola} rango={Array.isArray(perfil.rangos) ? perfil.rangos.find((r) => r?.cola?.id === cola) : undefined} />
        ))}
      </ul>
    </section>
  )
}

function FilaRango({ cola, rango }: { cola: ColaRango; rango: Rango | undefined }) {
  const { t, idioma } = useIdioma()
  const partes = partesRango(t, rango?.tier, rango?.division, rango?.lp)
  const victorias = numero(rango?.victorias)
  const derrotas = numero(rango?.derrotas)
  const total = victorias !== null && derrotas !== null ? victorias + derrotas : 0
  const winrate = partes && total > 0 ? ((victorias ?? 0) / total) * 100 : null

  return (
    <li className="tarjeta-rango__fila">
      {partes ? (
        <img
          className="tarjeta-rango__emblema"
          src={urlEmblema(partes.clave)}
          alt={t('rango.emblema').replace('{tier}', partes.nombre)}
          width={56}
          height={56}
        />
      ) : (
        // Sin rango: el emblema de Hierro en gris, decorativo ("Sin rango" va como texto).
        <img className="tarjeta-rango__emblema tarjeta-rango__emblema--sin-rango" src={urlEmblema('hierro')} alt="" width={56} height={56} />
      )}
      <div className="tarjeta-rango__rango">
        <span className="tarjeta-rango__cola">{t(NOMBRE_COLA[cola])}</span>
        <span className="tarjeta-rango__tier">
          {partes ? [partes.nombre, partes.division].filter(Boolean).join(' ') : t('rango.sinRango')}
        </span>
        {partes?.lp != null && <span className="tarjeta-rango__lp">{t('rango.lp').replace('{lp}', String(partes.lp))}</span>}
      </div>
      {winrate !== null && (
        <div className="tarjeta-rango__vd">
          <span>{t('lateral.vd').replace('{v}', String(victorias)).replace('{d}', String(derrotas))}</span>
          <span className={`tarjeta-rango__wr ${claseNivel(nivelDeWinrate(winrate))}`}>
            {t('lateral.wr').replace('{wr}', formatoPorcentaje(winrate / 100, idioma))}
          </span>
        </div>
      )}
    </li>
  )
}
