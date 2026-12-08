// Riot ID (Nombre#TAG) con las mismas reglas que el backend (RiotId.java). En el cliente es solo
// para avisar antes; la validación que vale es la del servidor.
const NOMBRE = /^[\p{L}\p{M}\p{N} ._]{3,16}$/u
const ETIQUETA = /^[\p{L}\p{N}]{3,5}$/u

export type RiotId = { nombre: string; etiqueta: string }

const normalizar = (valor: string) => valor.normalize('NFC').trim().replace(/\s+/g, ' ')

/** Nombre#TAG → RiotId, o null si no tiene el formato válido. */
export function parsearRiotId(texto: string): RiotId | null {
  const partes = texto.split('#')
  if (partes.length !== 2) return null
  const nombre = normalizar(partes[0])
  const etiqueta = normalizar(partes[1])
  return NOMBRE.test(nombre) && ETIQUETA.test(etiqueta) ? { nombre, etiqueta } : null
}

/** Segmento de URL Nombre-TAG (el # no puede ir en una ruta); el backend corta por el último guion. */
export const riotIdEnRuta = ({ nombre, etiqueta }: RiotId) => `${nombre}-${etiqueta}`

/** Inversa de riotIdEnRuta, para leer la URL. */
export function riotIdDeRuta(segmento: string): RiotId | null {
  const corte = segmento.lastIndexOf('-')
  if (corte < 0) return null
  return parsearRiotId(`${segmento.slice(0, corte)}#${segmento.slice(corte + 1)}`)
}
