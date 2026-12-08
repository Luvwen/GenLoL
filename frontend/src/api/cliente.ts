import { API_URL } from '../config'

/** Error de la API con el código estable de problem+json (docs/api-lectura.md). */
export class ApiError extends Error {
  readonly estado: number
  readonly codigo: string
  readonly reintentarEnSegundos?: number

  constructor(estado: number, codigo: string, reintentarEnSegundos?: number) {
    super(codigo)
    this.name = 'ApiError'
    this.estado = estado
    this.codigo = codigo
    this.reintentarEnSegundos = reintentarEnSegundos
  }
}

/** Sin respuesta del servidor (red caída, API dormida que no despertó, CORS). */
export const SIN_CONEXION = 'SIN_CONEXION'
/** La API respondió OK pero con un cuerpo que no es JSON. */
export const RESPUESTA_INVALIDA = 'RESPUESTA_INVALIDA'

async function pedir<T>(metodo: 'GET' | 'POST', ruta: string, signal?: AbortSignal): Promise<T> {
  let respuesta: Response
  try {
    respuesta = await fetch(`${API_URL}${ruta}`, { method: metodo, signal, headers: { Accept: 'application/json' } })
  } catch (e) {
    if (signal?.aborted) throw e
    throw new ApiError(0, SIN_CONEXION)
  }
  if (respuesta.ok) {
    try {
      return (await respuesta.json()) as T
    } catch (e) {
      if (signal?.aborted) throw e
      // Cuerpo vacío o no JSON (p. ej. una página del proxy): error tipado, no un SyntaxError suelto.
      throw new ApiError(respuesta.status, RESPUESTA_INVALIDA)
    }
  }

  let codigo = 'ERROR_HTTP'
  try {
    const cuerpo = (await respuesta.json()) as { codigo?: unknown }
    if (typeof cuerpo.codigo === 'string') codigo = cuerpo.codigo
  } catch (e) {
    if (signal?.aborted) throw e
    // Cuerpo vacío o no JSON: queda el código genérico.
  }
  const reintento = Number(respuesta.headers.get('Retry-After'))
  throw new ApiError(respuesta.status, codigo, Number.isFinite(reintento) && reintento > 0 ? reintento : undefined)
}

export const apiGet = <T,>(ruta: string, signal?: AbortSignal) => pedir<T>('GET', ruta, signal)
export const apiPost = <T,>(ruta: string, signal?: AbortSignal) => pedir<T>('POST', ruta, signal)

/** Segmento de ruta seguro: los Riot ID pueden traer espacios, acentos o símbolos. */
export const segmento = (valor: string) => encodeURIComponent(valor)
