import { useId } from 'react'
import type { PuntoLp } from '../api/perfiles'
import { useIdioma } from '../i18n/idioma'
import { TIERS_RIOT, textoRango } from './InsigniaRango'

const ANCHO = 320
const ALTO = 120
const MARGEN = 10
const MAESTRO = TIERS_RIOT.indexOf('MASTER')
const DIVISION: Record<string, number> = { IV: 0, III: 1, II: 2, I: 3 }
const LP_MAXIMO = 100_000

export type PuntoValido = PuntoLp & { instante: number; valor: number }
export type Marca = { x: number; y: number; sube: boolean; punto: PuntoValido }
export type Geometria = {
  linea: string
  puntos: { x: number; y: number }[]
  divisiones: Marca[]
  pico: { x: number; y: number; punto: PuntoValido }
  validos: PuntoValido[]
}

/**
 * LP "absoluto" para comparar puntos de distintos tiers: 400 por tier y 100 por división hasta
 * Diamante; de Maestro para arriba es una sola escala de LP. null si el punto no es válido.
 */
export function valorLp(tier: unknown, division: unknown, lp: unknown): number | null {
  const indice = TIERS_RIOT.indexOf(tier as (typeof TIERS_RIOT)[number])
  if (indice < 0 || typeof lp !== 'number' || !Number.isInteger(lp) || lp < 0 || lp > LP_MAXIMO) return null
  if (indice >= MAESTRO) return MAESTRO * 400 + lp
  const paso = typeof division === 'string' ? DIVISION[division] : undefined
  if (paso === undefined) return null
  return indice * 400 + paso * 100 + Math.min(lp, 100)
}

/** Puntos válidos ordenados por fecha; los mal formados se descartan. */
export function puntosValidos(serie: unknown): PuntoValido[] {
  if (!Array.isArray(serie)) return []
  return serie
    .flatMap((p: PuntoLp) => {
      const instante = typeof p?.fecha === 'string' ? Date.parse(p.fecha) : Number.NaN
      const valor = valorLp(p?.tier, p?.division, p?.lp)
      return Number.isFinite(instante) && valor !== null ? [{ ...p, instante, valor }] : []
    })
    .sort((a, b) => a.instante - b.instante)
}

/** Geometría del gráfico; null sin puntos válidos. Con uno solo, un punto al centro (KAN-56). Coordenadas siempre finitas. */
export function geometriaLp(serie: unknown): Geometria | null {
  const validos = puntosValidos(serie)
  if (validos.length === 0) return null
  const desde = validos[0].instante
  const lapso = validos[validos.length - 1].instante - desde
  const valores = validos.map((p) => p.valor)
  const minimo = Math.min(...valores)
  const rango = Math.max(...valores) - minimo
  const util = { x: ANCHO - 2 * MARGEN, y: ALTO - 2 * MARGEN }

  const puntos = validos.map((p, i) => {
    const fraccionX = lapso > 0 ? (p.instante - desde) / lapso : validos.length > 1 ? i / (validos.length - 1) : 0.5
    const fraccionY = rango > 0 ? (p.valor - minimo) / rango : 0.5
    return { x: redondear(MARGEN + fraccionX * util.x), y: redondear(ALTO - MARGEN - fraccionY * util.y) }
  })
  if (!puntos.every((p) => Number.isFinite(p.x) && Number.isFinite(p.y))) return null

  const divisiones = validos.flatMap((p, i) => {
    const previo = validos[i - 1]
    if (!previo || (p.tier === previo.tier && (p.division ?? null) === (previo.division ?? null))) return []
    // Con cambio de tier decide el tier: de Maestro para arriba el valor es solo el LP.
    const tier = TIERS_RIOT.indexOf(p.tier as (typeof TIERS_RIOT)[number])
    const tierPrevio = TIERS_RIOT.indexOf(previo.tier as (typeof TIERS_RIOT)[number])
    return [{ ...puntos[i], sube: tier !== tierPrevio ? tier > tierPrevio : p.valor > previo.valor, punto: p }]
  })
  const indicePico = valores.indexOf(Math.max(...valores))

  return {
    linea: puntos.map((p) => `${p.x},${p.y}`).join(' '),
    puntos,
    divisiones,
    pico: { ...puntos[indicePico], punto: validos[indicePico] },
    validos,
  }
}

const redondear = (n: number) => Math.round(n * 10) / 10

/** Gráfico de LP en SVG propio (sin librería, sin estilos inline). El texto del pie es su alternativa. */
export function GraficoLp({ serie }: { serie: PuntoLp[] }) {
  const { t } = useIdioma()
  const idPie = useId()
  const geometria = geometriaLp(serie)

  if (!geometria) return <p className="grafico-lp__vacio">{t('lp.insuficientes')}</p>

  const { linea, divisiones, pico, validos } = geometria
  const rango = (p: PuntoValido) => textoRango(t, p.tier, p.division, p.lp)
  const cambios =
    divisiones.length === 0
      ? t('lp.sinCambios')
      : divisiones.length === 1
        ? t('lp.cambioUno')
        : t('lp.cambios').replace('{n}', String(divisiones.length))

  return (
    <figure className="grafico-lp" aria-labelledby={idPie}>
      <svg className="grafico-lp__svg" viewBox={`0 0 ${ANCHO} ${ALTO}`} aria-hidden="true" focusable="false">
        <polyline className="grafico-lp__linea" points={linea} fill="none" />
        {divisiones.map((m, i) => (
          <circle
            key={`d${i}`}
            className={m.sube ? 'grafico-lp__marca grafico-lp__marca--sube' : 'grafico-lp__marca grafico-lp__marca--baja'}
            cx={m.x}
            cy={m.y}
            r={4}
            data-testid="marca-division"
          />
        ))}
        <circle className="grafico-lp__pico" cx={pico.x} cy={pico.y} r={5} data-testid="marca-pico" />
      </svg>
      <figcaption id={idPie} className="grafico-lp__pie">
        <span className="solo-lector">
          {t('lp.resumen').replace('{desde}', rango(validos[0])).replace('{hasta}', rango(validos[validos.length - 1]))}
        </span>{' '}
        {/* Los espacios entre spans separan las frases para los lectores; en flex no se ven. */}
        <span>{t('lp.pico').replace('{rango}', rango(pico.punto))}.</span>{' '}
        <span>{cambios}.</span>
      </figcaption>
    </figure>
  )
}
