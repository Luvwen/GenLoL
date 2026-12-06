// Textos en español. Es la fuente de las claves: en.ts tiene que traducir todas.
export const es = {
  'app.nombre': 'GenLoL',
  'app.lema': 'Qué tan bien jugaste cada partida.',
  'idioma.etiqueta': 'Idioma',
  'region.etiqueta': 'Región',
  'estado.cargando': 'Cargando…',
  'estado.error': 'Algo salió mal. Probá de nuevo en un rato.',
  'estado.reintentar': 'Reintentar',
  'estado.vacio': 'No hay nada para mostrar.',
  'api.estado': 'API',
  'api.comprobando': 'Comprobando…',
  'api.conectada': 'Conectada',
  'api.sinConexion': 'Sin conexión',
  'noEncontrada.titulo': 'Página no encontrada',
  'noEncontrada.volver': 'Volver al inicio',
  'pie.riot':
    'GenLoL no está respaldado por Riot Games y no refleja las opiniones de Riot Games ni de nadie involucrado oficialmente en la producción o gestión de League of Legends.',
} as const

export type Clave = keyof typeof es
export type Diccionario = Record<Clave, string>
