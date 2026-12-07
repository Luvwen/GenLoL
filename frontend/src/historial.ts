import { COLAS_HISTORIAL, ID_CAMPEON, type ColaHistorial, type FiltrosHistorial, type PartidaResumen } from './api/perfiles'
import { ROLES } from './roles'

/*
 * Lógica pura del historial v2 (KAN-48): resumen de las Partidas cargadas, tramos de color y
 * filtros leídos de la URL. Sin React, para probarla sola.
 */

export type ResumenPartidas = {
  victorias: number
  derrotas: number
  /** De 0 a 100, sin redondear; null sin victorias ni derrotas (solo Remakes o lista vacía). */
  winrate: number | null
  notaPromedio: number | null
  puestoPromedio: number | null
}

const promedio = (valores: number[]) => (valores.length === 0 ? null : valores.reduce((a, b) => a + b, 0) / valores.length)

/** Resumen sobre las Partidas cargadas. Un Remake no cuenta como victoria ni derrota. */
export function resumir(partidas: readonly PartidaResumen[]): ResumenPartidas {
  const jugadas = partidas.filter((p) => p.estado !== 'REMAKE')
  const victorias = jugadas.filter((p) => p.gano).length
  const derrotas = jugadas.length - victorias
  return {
    victorias,
    derrotas,
    winrate: jugadas.length === 0 ? null : (victorias / jugadas.length) * 100,
    notaPromedio: promedio(partidas.flatMap((p) => (p.nota === null ? [] : [p.nota]))),
    puestoPromedio: promedio(partidas.flatMap((p) => (p.puesto === null ? [] : [p.puesto]))),
  }
}

export type TramoWinrate = 'carmesi' | 'rojo-intenso' | 'rojo' | 'rojo-leve' | 'celeste' | 'azul-dorado' | 'dorado'

/**
 * Tramo de color del % de victorias, en tramos de 10 (decisión del 2026-12-07). Se usa el % redondeado,
 * el mismo que se muestra como texto: así el color y el número nunca se contradicen.
 */
export function tramoWinrate(winrate: number): TramoWinrate {
  const pct = Math.round(winrate)
  if (pct < 20) return 'carmesi'
  if (pct < 30) return 'rojo-intenso'
  if (pct < 40) return 'rojo'
  if (pct < 50) return 'rojo-leve'
  if (pct < 60) return 'celeste'
  if (pct < 70) return 'azul-dorado'
  return 'dorado'
}

export type NivelNota = 'baja' | 'media' | 'alta' | 'excelente'

/** Color de la Nota (0 a 10): menos de 5 baja, hasta 7 media, hasta 8,5 alta y desde ahí excelente. */
export function nivelNota(nota: number): NivelNota {
  if (nota < 5) return 'baja'
  if (nota < 7) return 'media'
  if (nota < 8.5) return 'alta'
  return 'excelente'
}

const esCola = (valor: number): valor is ColaHistorial => (COLAS_HISTORIAL as readonly number[]).includes(valor)

/** Filtros desde la URL: cualquier valor fuera de las listas cerradas se ignora (queda sin filtro). */
export function filtrosDeUrl(parametros: URLSearchParams): FiltrosHistorial {
  const filtros: FiltrosHistorial = {}
  const cola = parametros.get('cola')
  if (cola && /^\d{3}$/.test(cola) && esCola(Number(cola))) filtros.cola = Number(cola) as ColaHistorial
  const campeon = parametros.get('campeon')
  if (campeon && ID_CAMPEON.test(campeon)) filtros.campeon = Number(campeon)
  const rol = parametros.get('rol')
  if (rol && ROLES.has(rol)) filtros.rol = rol
  return filtros
}

/** Parámetros de URL de los filtros (sin los vacíos). */
export function parametrosDeFiltros(filtros: FiltrosHistorial): Record<string, string> {
  const salida: Record<string, string> = {}
  if (filtros.cola !== undefined) salida.cola = String(filtros.cola)
  if (filtros.campeon !== undefined) salida.campeon = String(filtros.campeon)
  if (filtros.rol !== undefined) salida.rol = filtros.rol
  return salida
}

export const sinFiltros = (f: FiltrosHistorial) => f.cola === undefined && f.campeon === undefined && f.rol === undefined

/** Une páginas sin repetir Partidas: si entra una nueva mientras se navega, el offset corre una fila. */
export function unir(actuales: readonly PartidaResumen[], nuevas: readonly PartidaResumen[]): PartidaResumen[] {
  const vistas = new Set(actuales.map((p) => p.id))
  return [...actuales, ...nuevas.filter((p) => !vistas.has(p.id))]
}
