// Búsquedas recientes (KAN-51). Viven solo en el localStorage de este navegador: nunca se mandan
// al servidor. Lo que se lee de ahí no es confiable, así que cada entrada se valida antes de usarla.
import { esRegion, type CodigoRegion } from './regiones'
import { parsearRiotId } from './riotId'

export type Reciente = { region: CodigoRegion; nombre: string; tag: string }

export const CLAVE_RECIENTES = 'genlol.recientes'
export const MAXIMO_RECIENTES = 10

/** Valida una entrada leída del almacenamiento: región de la lista cerrada y Riot ID con el formato válido. */
function validar(valor: unknown): Reciente | null {
  if (typeof valor !== 'object' || valor === null) return null
  const { region, nombre, tag } = valor as Record<string, unknown>
  if (!esRegion(region) || typeof nombre !== 'string' || typeof tag !== 'string') return null
  // parsearRiotId exige nombre de 3 a 16 y TAG de 3 a 5, con los caracteres que acepta Riot.
  const riotId = parsearRiotId(`${nombre}#${tag}`)
  return riotId ? { region, nombre: riotId.nombre, tag: riotId.etiqueta } : null
}

const misma = (a: Reciente, b: Reciente) =>
  a.region === b.region && a.nombre.toLowerCase() === b.nombre.toLowerCase() && a.tag.toLowerCase() === b.tag.toLowerCase()

/** Las búsquedas recientes, la más nueva primero. Vacía si no hay almacenamiento o el contenido está corrupto. */
export function leerRecientes(): Reciente[] {
  let datos: unknown
  try {
    const crudo = localStorage.getItem(CLAVE_RECIENTES)
    if (!crudo) return []
    datos = JSON.parse(crudo)
  } catch {
    return []
  }
  if (!Array.isArray(datos)) return []
  const recientes: Reciente[] = []
  for (const valor of datos) {
    const reciente = validar(valor)
    if (reciente && !recientes.some((r) => misma(r, reciente))) recientes.push(reciente)
    if (recientes.length === MAXIMO_RECIENTES) break
  }
  return recientes
}

function escribir(recientes: Reciente[]): void {
  try {
    localStorage.setItem(CLAVE_RECIENTES, JSON.stringify(recientes))
  } catch {
    // Sin almacenamiento: no se recuerda la búsqueda y la página sigue igual.
  }
}

/** Guarda una búsqueda exitosa al principio, sin duplicados y con un máximo de MAXIMO_RECIENTES. */
export function guardarReciente(reciente: Reciente): void {
  const valida = validar(reciente)
  if (!valida) return
  escribir([valida, ...leerRecientes().filter((r) => !misma(r, valida))].slice(0, MAXIMO_RECIENTES))
}

export function borrarRecientes(): void {
  try {
    localStorage.removeItem(CLAVE_RECIENTES)
  } catch {
    // Sin almacenamiento no hay nada que borrar.
  }
}
