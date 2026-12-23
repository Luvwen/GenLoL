import type { ReactNode } from 'react'
import type { BanRate, Categoria, EstadisticasCampeon, PickRate, SinBanRate, SinCategoria } from '../api/campeones'
import { formatoNumero } from '../formato'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'

/*
 * Categoría, pick rate y ban rate de la cabecera del campeón (KAN-116). Cada cifra dice sobre qué se calcula y,
 * si falta, por qué: "sin datos" y "no se mide" nunca se muestran como 0 %.
 */

/** Cifra que todavía no llegó o que no existe. */
const SIN_VALOR = '–'

const MOTIVO_BAN: Record<SinBanRate, Clave> = { SIN_DATOS: 'campeon.banSinDatos', FILTRO_DE_RANGO: 'campeon.banConRango' }
const MOTIVO_CATEGORIA: Record<SinCategoria, Clave> = {
  MUESTRA_INSUFICIENTE: 'campeon.categoriaMuestra',
  POCOS_COMPARABLES: 'campeon.categoriaComparables',
  NO_DISPONIBLE: 'campeon.noDisponible',
}

/** @param datos null mientras carga o si falló: se mantiene el lugar de cada cifra */
export function MedidasCampeon({ datos, conRango }: { datos: EstadisticasCampeon | null; conRango: boolean }) {
  const { t } = useIdioma()
  return (
    <div className="ficha-medidas">
      <dl className="ficha-medidas__lista">
        <Medida etiqueta={t('campeon.categoria')} {...useCategoria(datos?.categoria)} />
        <Medida etiqueta={t('campeon.pickRate')} {...usePickRate(datos?.pickRate, conRango)} />
        <Medida etiqueta={t('campeon.banRate')} {...useBanRate(datos?.banRate)} />
      </dl>
      <div className="ficha-medidas__pie">
        <p>{t('campeon.representatividad')}</p>
        <details className="ficha-medidas__ayuda">
          <summary>{t('campeon.categoriaAyuda')}</summary>
          <p>{t('campeon.categoriaFormula')}</p>
          <p>{t('campeon.categoriaCortes')}</p>
        </details>
      </div>
    </div>
  )
}

type Contenido = { valor: ReactNode; nota?: string }

function Medida({ etiqueta, valor, nota }: Contenido & { etiqueta: string }) {
  return (
    <div className="ficha-medidas__medida">
      <dt>{etiqueta}</dt>
      <dd className="ficha-medidas__valor">{valor}</dd>
      {nota && <dd className="ficha-medidas__nota">{nota}</dd>}
    </div>
  )
}

/* En los tres, undefined es "sin respuesta todavía" y null, "no disponible". */

function useCategoria(categoria: Categoria | undefined): Contenido {
  const { t, idioma } = useIdioma()
  if (!categoria) return { valor: SIN_VALOR }
  if ('motivo' in categoria) return { valor: <span className="ficha-medidas__sin">{t('campeon.sinCategoria')}</span>, nota: t(MOTIVO_CATEGORIA[categoria.motivo]) }
  const { letra, puntaje, comparados, usaBanRate } = categoria
  return {
    valor: (
      <>
        <span className={`ficha-medidas__letra ficha-medidas__letra--${letra.toLowerCase()}`}>{letra}</span>
        <span className="ficha-medidas__puntaje">{t('campeon.puntaje').replace('{puntaje}', formatoNumero(puntaje, idioma, 1))}</span>
      </>
    ),
    nota: t(usaBanRate ? 'campeon.comparados' : 'campeon.comparadosSinBan').replace('{n}', formatoNumero(comparados, idioma)),
  }
}

function usePickRate(pick: PickRate | null | undefined, conRango: boolean): Contenido {
  const { t, idioma } = useIdioma()
  if (pick === undefined) return { valor: SIN_VALOR }
  if (!pick) return { valor: SIN_VALOR, nota: t('campeon.noDisponible') }
  if (pick.valor === null) return { valor: SIN_VALOR, nota: t('campeon.pickSinBase') }
  const una = pick.base === 1
  // Con rango, la base son jugadores y no partidas: se aclara para que no se lea como un porcentaje de ella.
  const nota: Clave = conRango
    ? una ? 'campeon.pickBaseRangoUna' : 'campeon.pickBaseRango'
    : una ? 'campeon.pickBaseUna' : 'campeon.pickBase'
  return {
    valor: `${formatoNumero(pick.valor, idioma, 1)}%`,
    nota: t(nota).replace('{n}', formatoNumero(pick.base, idioma)),
  }
}

function useBanRate(ban: BanRate | null | undefined): Contenido {
  const { t, idioma } = useIdioma()
  if (ban === undefined) return { valor: SIN_VALOR }
  if (!ban) return { valor: SIN_VALOR, nota: t('campeon.noDisponible') }
  if ('motivo' in ban) return { valor: SIN_VALOR, nota: t(MOTIVO_BAN[ban.motivo]) }
  return {
    valor: `${formatoNumero(ban.valor, idioma, 1)}%`,
    nota: t(ban.conDato === 1 ? 'campeon.banBaseUna' : 'campeon.banBase')
      .replace('{n}', formatoNumero(ban.baneos, idioma))
      .replace('{total}', formatoNumero(ban.conDato, idioma)),
  }
}
