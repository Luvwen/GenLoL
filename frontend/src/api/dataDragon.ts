import type { Idioma } from '../i18n/idioma'

/**
 * Nombres e imágenes de campeones desde Data Dragon, el CDN público de Riot (KAN-35).
 * Lo pide el navegador directo: la CSP solo abre este host en connect-src e img-src.
 * Todo lo que llega se valida antes de armar URLs o mostrarse; ante cualquier falla, el llamador
 * se queda con el texto "Campeón {id}".
 */
export const DATA_DRAGON = 'https://ddragon.leagueoflegends.com'

export type Campeon = { nombre: string; imagen: string }
export type Catalogo = ReadonlyMap<number, Campeon>

const LOCALES: Record<Idioma, string> = { es: 'es_MX', en: 'en_US' }
const VIGENCIA_MS = 24 * 60 * 60 * 1000
const CLAVE_CACHE = 'genlol.ddragon.'
const VERSION = /^\d{1,3}\.\d{1,3}\.\d{1,3}$/
const ID = /^[A-Za-z0-9]{1,40}$/
const CLAVE = /^\d{1,6}$/
const MAX_NOMBRE = 40

// Sin cookies ni Referer: Riot no recibe la URL de la página (lleva el Riot ID) ni nada propio.
const OPCIONES: RequestInit = { credentials: 'omit', referrerPolicy: 'no-referrer', headers: { Accept: 'application/json' } }

type Guardado = { version: string; guardado: number; campeones: [number, string, string][] }

const enMemoria = new Map<Idioma, Catalogo>()
/** Versión validada del último catálogo armado (descargado o leído de la caché). */
let versionVigente: string | null = null
const enVuelo = new Map<Idioma, Promise<Catalogo>>()

/** Solo para tests: olvida la caché en memoria y las peticiones en vuelo. */
export function reiniciarCatalogo() {
  enMemoria.clear()
  enVuelo.clear()
  versionVigente = null
}

export const urlImagen = (version: string, id: string) => `${DATA_DRAGON}/cdn/${version}/img/champion/${id}.png`

const ICONO_MAXIMO = 100_000

/**
 * URL del ícono de invocador (KAN-41). Se arma solo con un entero acotado y una versión validada:
 * nunca con una URL que venga de la API. Cualquier otra cosa da null (sin petición).
 */
export function urlIcono(version: unknown, iconoId: unknown): string | null {
  if (typeof version !== 'string' || !VERSION.test(version)) return null
  if (!esIconoId(iconoId)) return null
  return `${DATA_DRAGON}/cdn/${version}/img/profileicon/${iconoId}.png`
}

/** Id de ícono aceptable: entero entre 0 y 100000. */
export function esIconoId(iconoId: unknown): iconoId is number {
  return typeof iconoId === 'number' && Number.isInteger(iconoId) && iconoId >= 0 && iconoId <= ICONO_MAXIMO
}

/** Versión vigente de Data Dragon: la del catálogo del idioma (misma caché y petición en vuelo). */
export async function cargarVersion(idioma: Idioma): Promise<string> {
  await cargarCatalogo(idioma)
  if (!versionVigente) throw new Error('sin versión de Data Dragon')
  return versionVigente
}

/** Catálogo de campeones del idioma; una sola petición en vuelo por idioma, caché de 24 h. */
export function cargarCatalogo(idioma: Idioma, ahora: () => number = Date.now): Promise<Catalogo> {
  const listo = enMemoria.get(idioma)
  if (listo) return Promise.resolve(listo)
  const pendiente = enVuelo.get(idioma)
  if (pendiente) return pendiente

  const promesa = (async () => {
    const catalogo = leerCache(idioma, ahora()) ?? (await descargar(idioma, ahora()))
    enMemoria.set(idioma, catalogo)
    return catalogo
  })().finally(() => enVuelo.delete(idioma))
  enVuelo.set(idioma, promesa)
  return promesa
}

async function descargar(idioma: Idioma, ahora: number): Promise<Catalogo> {
  const versiones: unknown = await pedirJson(`${DATA_DRAGON}/api/versions.json`)
  const version = Array.isArray(versiones) ? versiones[0] : undefined
  if (typeof version !== 'string' || !VERSION.test(version)) throw new Error('versión de Data Dragon inválida')

  const datos: unknown = await pedirJson(`${DATA_DRAGON}/cdn/${version}/data/${LOCALES[idioma]}/champion.json`)
  const campeones = extraer(datos)
  if (campeones.length === 0) throw new Error('catálogo de Data Dragon vacío')

  guardarCache(idioma, { version, guardado: ahora, campeones })
  return armar(version, campeones)
}

async function pedirJson(url: string): Promise<unknown> {
  const respuesta = await fetch(url, OPCIONES)
  if (!respuesta.ok) throw new Error(`Data Dragon respondió ${respuesta.status}`)
  return respuesta.json()
}

/** Entrada válida del catálogo: clave numérica, id alfanumérico (va en la URL) y nombre corto. */
function valida(clave: unknown, id: unknown, nombre: unknown): [number, string, string] | null {
  const textoClave = typeof clave === 'number' ? String(clave) : clave
  if (typeof textoClave !== 'string' || !CLAVE.test(textoClave)) return null
  if (typeof id !== 'string' || !ID.test(id)) return null
  if (typeof nombre !== 'string' || nombre.trim() === '' || nombre.length > MAX_NOMBRE) return null
  return [Number(textoClave), id, nombre]
}

/** Toma solo las entradas bien formadas; las demás se ignoran (quedan con el texto de respaldo). */
function extraer(datos: unknown): [number, string, string][] {
  const data = (datos as { data?: unknown } | null)?.data
  if (!data || typeof data !== 'object') return []
  return Object.values(data as Record<string, unknown>).flatMap((valor) => {
    const { key, id, name } = (valor ?? {}) as { key?: unknown; id?: unknown; name?: unknown }
    const entrada = valida(key, id, name)
    return entrada ? [entrada] : []
  })
}

function armar(version: string, campeones: [number, string, string][]): Catalogo {
  versionVigente = version
  return new Map(campeones.map(([clave, id, nombre]) => [clave, { nombre, imagen: urlImagen(version, id) }]))
}

function leerCache(idioma: Idioma, ahora: number): Catalogo | null {
  try {
    const crudo = localStorage.getItem(CLAVE_CACHE + idioma)
    if (!crudo) return null
    const guardado = JSON.parse(crudo) as Partial<Guardado>
    const { version, campeones } = guardado
    if (typeof guardado.guardado !== 'number' || ahora - guardado.guardado > VIGENCIA_MS || guardado.guardado > ahora) return null
    if (typeof version !== 'string' || !VERSION.test(version) || !Array.isArray(campeones)) return null
    // Se revalida: localStorage lo puede tocar cualquier script del mismo origen.
    const validos = campeones.flatMap((c) => {
      const entrada = Array.isArray(c) ? valida(c[0], c[1], c[2]) : null
      return entrada ? [entrada] : []
    })
    return validos.length > 0 ? armar(version, validos) : null
  } catch {
    return null
  }
}

function guardarCache(idioma: Idioma, valor: Guardado) {
  try {
    localStorage.setItem(CLAVE_CACHE + idioma, JSON.stringify(valor))
  } catch {
    // Sin almacenamiento: queda la caché en memoria de esta visita.
  }
}
