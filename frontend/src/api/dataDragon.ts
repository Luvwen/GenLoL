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
/** Id de texto de Data Dragon por clave numérica (KAN-83): es el mismo en todos los idiomas. */
const idsPorClave = new Map<number, string>()

/** Solo para tests: olvida la caché en memoria y las peticiones en vuelo. */
export function reiniciarCatalogo() {
  enMemoria.clear()
  enVuelo.clear()
  idsPorClave.clear()
  versionVigente = null
}

/**
 * Artes de fondo del campeón, por orden de preferencia, a partir de la URL (ya validada) de su ícono.
 * El centrado falta para alguno (Fiddlesticks): queda el completo.
 */
export function urlsArte(imagen: string): string[] {
  const id = /\/img\/champion\/([A-Za-z0-9]+)\.png$/.exec(imagen)?.[1]
  return id ? ['centered', 'splash'].map((tipo) => `${DATA_DRAGON}/cdn/img/champion/${tipo}/${id}_0.jpg`) : []
}

export const urlImagen = (version: string, id: string) => `${DATA_DRAGON}/cdn/${version}/img/champion/${id}.png`

/** Mismo tope que valida el backend al guardar el ícono (KAN-56). */
const ICONO_MAXIMO = 99_999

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
  for (const [clave, id] of campeones) idsPorClave.set(clave, id)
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

/*
 * Ítems, hechizos de invocador y runas (KAN-48). Misma política que los campeones: solo este host,
 * versión validada, caché de 24 h por idioma y cada archivo de imagen validado antes de armar la URL.
 * Nunca se usa una URL completa que venga en el JSON.
 */

export type Recurso = { nombre: string; imagen: string }
export type Recursos = {
  items: ReadonlyMap<number, Recurso>
  hechizos: ReadonlyMap<number, Recurso>
  /** Runas y estilos (árboles) por id de perk. */
  runas: ReadonlyMap<number, Recurso>
  /** Árboles de runas (KAN-82): id de estilo → slots en orden (el primero es el de piedras clave), cada uno con los ids de sus runas. */
  arboles: ReadonlyMap<number, readonly (readonly number[])[]>
}

/** Nombre de archivo o ruta relativa de imagen: sin esquema, sin "..", sin barra inicial. */
const ARCHIVO = /^[A-Za-z0-9_][A-Za-z0-9_/.-]*\.png$/
const MAX_RECURSO = 80
const CLAVE_RECURSOS = 'genlol.ddragon.recursos.'

export const archivoValido = (archivo: unknown): archivo is string =>
  typeof archivo === 'string' && archivo.length <= 200 && ARCHIVO.test(archivo) && !archivo.includes('..') && !archivo.includes('//')

type Entrada = [number, string, string]
type ArbolGuardado = [number, number[][]]
type Listas = { items: Entrada[]; hechizos: Entrada[]; runas: Entrada[]; arboles: ArbolGuardado[] }
type GuardadoRecursos = Listas & { version: string; guardado: number }

const recursosEnMemoria = new Map<Idioma, Recursos>()
const recursosEnVuelo = new Map<Idioma, Promise<Recursos>>()

/** Solo para tests. */
export function reiniciarRecursos() {
  recursosEnMemoria.clear()
  recursosEnVuelo.clear()
}

/** Ítems, hechizos y runas del idioma; una sola petición en vuelo por idioma, caché de 24 h. */
export function cargarRecursos(idioma: Idioma, ahora: () => number = Date.now): Promise<Recursos> {
  const listo = recursosEnMemoria.get(idioma)
  if (listo) return Promise.resolve(listo)
  const pendiente = recursosEnVuelo.get(idioma)
  if (pendiente) return pendiente

  const promesa = (async () => {
    const version = await cargarVersion(idioma)
    const guardados = leerRecursos(idioma, version, ahora())
    if (guardados) {
      recursosEnMemoria.set(idioma, guardados)
      return guardados
    }
    const { recursos, completos } = await descargarRecursos(idioma, version, ahora())
    // Una falla parcial no se cachea (ni en memoria ni en localStorage): la próxima carga reintenta.
    if (completos) recursosEnMemoria.set(idioma, recursos)
    return recursos
  })().finally(() => recursosEnVuelo.delete(idioma))
  recursosEnVuelo.set(idioma, promesa)
  return promesa
}

async function descargarRecursos(
  idioma: Idioma,
  version: string,
  ahora: number,
): Promise<{ recursos: Recursos; completos: boolean }> {
  const base = `${DATA_DRAGON}/cdn/${version}/data/${LOCALES[idioma]}`
  // Cada archivo falla por separado: sin runas se siguen viendo los ítems. null = falló.
  const [items, hechizos, runas] = await Promise.all([
    pedirJson(`${base}/item.json`).then(extraerItems, () => null),
    pedirJson(`${base}/summoner.json`).then(extraerHechizos, () => null),
    pedirJson(`${base}/runesReforged.json`).then(extraerRunas, () => null),
  ])
  const listas: Listas = { items: items ?? [], hechizos: hechizos ?? [], runas: runas?.runas ?? [], arboles: runas?.arboles ?? [] }
  if (listas.items.length + listas.hechizos.length + listas.runas.length === 0) throw new Error('recursos de Data Dragon vacíos')
  const completos = items !== null && hechizos !== null && runas !== null
  // Como el catálogo de campeones: nunca se guarda un error, solo descargas completas.
  if (completos) guardarRecursos(idioma, { version, guardado: ahora, ...listas })
  return { recursos: armarRecursos(version, listas), completos }
}

function entrada(clave: unknown, nombre: unknown, archivo: unknown): Entrada | null {
  const texto = typeof clave === 'number' ? String(clave) : clave
  if (typeof texto !== 'string' || !CLAVE.test(texto)) return null
  if (typeof nombre !== 'string' || nombre.trim() === '' || nombre.length > MAX_RECURSO) return null
  if (!archivoValido(archivo)) return null
  return [Number(texto), nombre, archivo]
}

const registros = (datos: unknown): [string, Record<string, unknown>][] => {
  const data = (datos as { data?: unknown } | null)?.data
  if (!data || typeof data !== 'object') return []
  return Object.entries(data as Record<string, unknown>).flatMap(([k, v]) =>
    v && typeof v === 'object' ? [[k, v as Record<string, unknown>] as [string, Record<string, unknown>]] : [],
  )
}

const archivoDe = (v: Record<string, unknown>) => (v.image as { full?: unknown } | undefined)?.full

/** item.json: la clave del objeto es el id del ítem. */
function extraerItems(datos: unknown): Entrada[] {
  return registros(datos).flatMap(([clave, v]) => {
    const e = entrada(clave, v.name, archivoDe(v))
    return e ? [e] : []
  })
}

/** summoner.json: el id numérico está en "key". */
function extraerHechizos(datos: unknown): Entrada[] {
  return registros(datos).flatMap(([, v]) => {
    const e = entrada(v.key, v.name, archivoDe(v))
    return e ? [e] : []
  })
}

/** runesReforged.json: árboles con slots de runas; cada uno con id, name e icon (ruta relativa). También arma la estructura de cada árbol. */
function extraerRunas(datos: unknown): { runas: Entrada[]; arboles: ArbolGuardado[] } {
  if (!Array.isArray(datos)) return { runas: [], arboles: [] }
  const salida: Entrada[] = []
  const arboles: ArbolGuardado[] = []
  for (const arbol of datos.slice(0, 10) as unknown[]) {
    const a = (arbol ?? {}) as { id?: unknown; name?: unknown; icon?: unknown; slots?: unknown }
    const e = entrada(a.id, a.name, a.icon)
    if (e) salida.push(e)
    if (!Array.isArray(a.slots)) continue
    const filas: number[][] = []
    for (const slot of a.slots.slice(0, 6) as unknown[]) {
      const runas = (slot as { runes?: unknown } | null)?.runes
      if (!Array.isArray(runas)) continue
      const fila: number[] = []
      for (const r of runas.slice(0, 6) as unknown[]) {
        const runa = (r ?? {}) as { id?: unknown; name?: unknown; icon?: unknown }
        const er = entrada(runa.id, runa.name, runa.icon)
        if (er) {
          salida.push(er)
          fila.push(er[0])
        }
      }
      if (fila.length > 0) filas.push(fila)
    }
    if (e && filas.length > 0) arboles.push([e[0], filas])
  }
  return { runas: salida, arboles }
}

/** Revalida los árboles guardados; null si el formato no es el esperado (caché vieja o adulterada). */
function revalidarArboles(crudo: unknown, runas: ReadonlySet<number>): ArbolGuardado[] | null {
  if (!Array.isArray(crudo) || crudo.length > 10) return null
  const salida: ArbolGuardado[] = []
  for (const a of crudo as unknown[]) {
    if (!Array.isArray(a) || a.length !== 2 || typeof a[0] !== 'number' || !Array.isArray(a[1]) || a[1].length > 6) return null
    if (!runas.has(a[0])) continue
    const filas: number[][] = []
    for (const f of a[1] as unknown[]) {
      if (!Array.isArray(f) || f.length > 6 || !f.every((x) => typeof x === 'number')) return null
      const validas = (f as number[]).filter((x) => runas.has(x))
      if (validas.length > 0) filas.push(validas)
    }
    if (filas.length > 0) salida.push([a[0], filas])
  }
  return salida
}

function armarRecursos(version: string, { items, hechizos, runas, arboles }: Listas): Recursos {
  const mapa = (lista: Entrada[], url: (archivo: string) => string) =>
    new Map(lista.map(([id, nombre, archivo]) => [id, { nombre, imagen: url(archivo) }]))
  return {
    items: mapa(items, (a) => `${DATA_DRAGON}/cdn/${version}/img/item/${a}`),
    hechizos: mapa(hechizos, (a) => `${DATA_DRAGON}/cdn/${version}/img/spell/${a}`),
    // Las runas no llevan versión en la ruta de la imagen.
    runas: mapa(runas, (a) => `${DATA_DRAGON}/cdn/img/${a}`),
    arboles: new Map(arboles),
  }
}

function leerRecursos(idioma: Idioma, version: string, ahora: number): Recursos | null {
  try {
    const crudo = localStorage.getItem(CLAVE_RECURSOS + idioma)
    if (!crudo) return null
    const g = JSON.parse(crudo) as Partial<GuardadoRecursos>
    if (typeof g.guardado !== 'number' || ahora - g.guardado > VIGENCIA_MS || g.guardado > ahora) return null
    // Otra versión de Data Dragon: los ids o las imágenes pueden haber cambiado.
    if (g.version !== version) return null
    // Se revalida todo: localStorage lo puede tocar cualquier script del mismo origen.
    const revalidar = (lista: unknown) =>
      Array.isArray(lista)
        ? lista.flatMap((x) => {
            const e = Array.isArray(x) ? entrada(x[0], x[1], x[2]) : null
            return e ? [e] : []
          })
        : []
    const items = revalidar(g.items)
    const hechizos = revalidar(g.hechizos)
    const runas = revalidar(g.runas)
    // Una caché anterior a KAN-82 (sin árboles) o con otro formato se trata como ausente: se vuelve a descargar.
    const arboles = revalidarArboles(g.arboles, new Set(runas.map(([id]) => id)))
    if (!arboles) return null
    return items.length + hechizos.length + runas.length > 0 ? armarRecursos(version, { items, hechizos, runas, arboles }) : null
  } catch {
    return null
  }
}

function guardarRecursos(idioma: Idioma, valor: GuardadoRecursos) {
  try {
    localStorage.setItem(CLAVE_RECURSOS + idioma, JSON.stringify(valor))
  } catch {
    // Sin almacenamiento (o lleno): queda la caché en memoria de esta visita.
  }
}

/*
 * Habilidades de un campeón (KAN-83): champion/{id}.json, pedido solo al ver el orden de habilidades.
 * Una sola petición por campeón e idioma (en memoria); una falla no se guarda y la próxima vista reintenta.
 */

/** Q, W, E y R en orden; null en la posición que llegó mal formada. */
export type HabilidadesCampeon = readonly (Recurso | null)[]

const habilidadesEnMemoria = new Map<string, Promise<HabilidadesCampeon>>()

/** Solo para tests. */
export function reiniciarHabilidades() {
  habilidadesEnMemoria.clear()
}

export function cargarHabilidades(idioma: Idioma, campeonId: number): Promise<HabilidadesCampeon> {
  const clave = `${idioma}:${campeonId}`
  const guardada = habilidadesEnMemoria.get(clave)
  if (guardada) return guardada
  const promesa = (async () => {
    const version = await cargarVersion(idioma)
    const id = idsPorClave.get(campeonId)
    // Campeón fuera del catálogo (nuevo o id desconocido): sin petición, quedan las letras.
    if (!id) throw new Error(`campeón ${campeonId} fuera del catálogo`)
    const datos = await pedirJson(`${DATA_DRAGON}/cdn/${version}/data/${LOCALES[idioma]}/champion/${encodeURIComponent(id)}.json`)
    const habilidades = extraerHabilidades(datos, id, version)
    if (habilidades.every((h) => h === null)) throw new Error('habilidades de Data Dragon vacías')
    return habilidades
  })()
  habilidadesEnMemoria.set(clave, promesa)
  promesa.catch(() => habilidadesEnMemoria.delete(clave))
  return promesa
}

function extraerHabilidades(datos: unknown, id: string, version: string): HabilidadesCampeon {
  const campeon = ((datos as { data?: Record<string, unknown> } | null)?.data ?? {})[id] as { spells?: unknown } | undefined
  const spells = Array.isArray(campeon?.spells) ? campeon.spells : []
  return [0, 1, 2, 3].map((i) => {
    const s = (spells[i] ?? {}) as { name?: unknown; image?: { full?: unknown } }
    if (typeof s.name !== 'string' || s.name.trim() === '' || s.name.length > MAX_RECURSO) return null
    const archivo = s.image?.full
    // Una habilidad es siempre un archivo suelto: sin subcarpetas.
    if (!archivoValido(archivo) || archivo.includes('/')) return null
    return { nombre: s.name, imagen: `${DATA_DRAGON}/cdn/${version}/img/spell/${archivo}` }
  })
}
