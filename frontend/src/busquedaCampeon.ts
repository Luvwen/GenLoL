/*
 * Búsqueda del filtro de campeón del historial (KAN-58). Lógica pura, sin React.
 * El texto buscado nunca sale del cliente ni se usa para armar expresiones regulares.
 */

/** Largo máximo del texto buscado: ningún nombre de campeón se acerca. */
export const LARGO_BUSQUEDA = 40
/** Cuántos de los más jugados van arriba. */
export const MAS_JUGADOS = 5

/**
 * Forma comparable de un nombre o de lo buscado: sin mayúsculas, tildes, apóstrofos, espacios ni
 * signos ("Kai'Sa" → "kaisa", "Nunu & Willump" → "nunuwillump").
 */
export function normalizar(texto: string): string {
  return texto
    .slice(0, LARGO_BUSQUEDA)
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]/gu, '')
}

export type OpcionCampeon = { id: number; nombre: string }
export type OpcionesCampeon = { masJugados: OpcionCampeon[]; resto: OpcionCampeon[] }

/**
 * Los más jugados de la cola activa (en su orden, hasta 5 y solo si existen entre las opciones) y el
 * resto en orden alfabético, sin duplicados. Con búsqueda, solo los que la contienen.
 */
export function ordenarOpciones(
  opciones: readonly OpcionCampeon[],
  masJugados: readonly number[],
  busqueda: string,
  idioma: string,
): OpcionesCampeon {
  const porId = new Map(opciones.map((o) => [o.id, o]))
  const arriba = [...new Set(masJugados)].flatMap((id) => porId.get(id) ?? []).slice(0, MAS_JUGADOS)
  const ids = new Set(arriba.map((o) => o.id))
  const resto = opciones.filter((o) => !ids.has(o.id)).sort((a, b) => a.nombre.localeCompare(b.nombre, idioma))

  const buscado = normalizar(busqueda)
  const coincide = (o: OpcionCampeon) => buscado === '' || normalizar(o.nombre).includes(buscado)
  return { masJugados: arriba.filter(coincide), resto: resto.filter(coincide) }
}
