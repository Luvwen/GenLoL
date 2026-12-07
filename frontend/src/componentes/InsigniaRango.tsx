import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'

export type Tier =
  | 'hierro'
  | 'bronce'
  | 'plata'
  | 'oro'
  | 'platino'
  | 'esmeralda'
  | 'diamante'
  | 'maestro'
  | 'gran-maestro'
  | 'retador'

/** Los 10 tiers de Riot, de menor a mayor. */
export const TIERS_RIOT = [
  'IRON',
  'BRONZE',
  'SILVER',
  'GOLD',
  'PLATINUM',
  'EMERALD',
  'DIAMOND',
  'MASTER',
  'GRANDMASTER',
  'CHALLENGER',
] as const

/**
 * Tier de Riot → clave propia. Lista cerrada: cualquier otro valor (desconocido, vacío, con otro formato)
 * es "sin rango". El valor de la API nunca llega a una clase CSS.
 */
export function tierDe(valor: unknown): Tier | null {
  switch (valor) {
    case 'IRON':
      return 'hierro'
    case 'BRONZE':
      return 'bronce'
    case 'SILVER':
      return 'plata'
    case 'GOLD':
      return 'oro'
    case 'PLATINUM':
      return 'platino'
    case 'EMERALD':
      return 'esmeralda'
    case 'DIAMOND':
      return 'diamante'
    case 'MASTER':
      return 'maestro'
    case 'GRANDMASTER':
      return 'gran-maestro'
    case 'CHALLENGER':
      return 'retador'
    default:
      return null
  }
}

const NOMBRE: Record<Tier, Clave> = {
  hierro: 'rango.hierro',
  bronce: 'rango.bronce',
  plata: 'rango.plata',
  oro: 'rango.oro',
  platino: 'rango.platino',
  esmeralda: 'rango.esmeralda',
  diamante: 'rango.diamante',
  maestro: 'rango.maestro',
  'gran-maestro': 'rango.granMaestro',
  retador: 'rango.retador',
}

/** De Maestro para arriba no hay divisiones y la insignia brilla. */
const ALTOS: ReadonlySet<Tier> = new Set(['maestro', 'gran-maestro', 'retador'])
const DIVISIONES: ReadonlySet<string> = new Set(['I', 'II', 'III', 'IV'])

export type PartesRango = { clave: Tier; nombre: string; division: string | null; lp: number | null }

/** Rango validado: tier de la lista cerrada, división solo debajo de Maestro y LP entero ≥ 0. null sin tier válido. */
export function partesRango(t: (clave: Clave) => string, tier: unknown, division?: unknown, lp?: unknown): PartesRango | null {
  const clave = tierDe(tier)
  if (!clave) return null
  return {
    clave,
    nombre: t(NOMBRE[clave]),
    division: !ALTOS.has(clave) && typeof division === 'string' && DIVISIONES.has(division) ? division : null,
    lp: typeof lp === 'number' && Number.isInteger(lp) && lp >= 0 ? lp : null,
  }
}

/** "Oro II 30 LP" como texto (para alternativas textuales); "Sin rango" si el tier no es válido. */
export function textoRango(t: (clave: Clave) => string, tier: unknown, division?: unknown, lp?: unknown): string {
  const partes = partesRango(t, tier, division, lp)
  if (!partes) return t('rango.sinRango')
  return [partes.nombre, partes.division, partes.lp !== null && t('rango.lp').replace('{lp}', String(partes.lp))]
    .filter(Boolean)
    .join(' ')
}

type Props = {
  /** Tier tal como lo devuelve la API (IRON … CHALLENGER). */
  tier?: string | null
  division?: string | null
  lp?: number | null
  /** Texto chico antes del rango, por ejemplo la cola o la temporada. */
  contexto?: string
}

/** Rectángulo con el color del tier; de Maestro para arriba con brillo. Sin tier válido: "Sin rango". */
export function InsigniaRango({ tier, division, lp, contexto }: Props) {
  const { t } = useIdioma()
  const clave = tierDe(tier)

  if (!clave) {
    return (
      <span className="insignia-rango insignia-rango--sin-rango" data-tier="sin-rango">
        {contexto && <span className="insignia-rango__contexto">{contexto} </span>}
        <span className="insignia-rango__tier">{t('rango.sinRango')}</span>
      </span>
    )
  }

  const alto = ALTOS.has(clave)
  const divisionValida = !alto && typeof division === 'string' && DIVISIONES.has(division) ? division : null
  const puntos = typeof lp === 'number' && Number.isInteger(lp) && lp >= 0 ? lp : null
  const clases = ['insignia-rango', `insignia-rango--${clave}`, alto && 'insignia-rango--brillo'].filter(Boolean).join(' ')

  return (
    <span className={clases} data-tier={clave}>
      {contexto && <span className="insignia-rango__contexto">{contexto} </span>}
      <span className="insignia-rango__tier">
        {t(NOMBRE[clave])}
        {divisionValida && ` ${divisionValida}`}
      </span>
      {puntos !== null && <span className="insignia-rango__lp"> {t('rango.lp').replace('{lp}', String(puntos))}</span>}
    </span>
  )
}
