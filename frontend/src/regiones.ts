// Regiones (plataformas) de Riot que soporta la API. Lista cerrada: coincide con Plataforma.java.
// El nombre visible sale de i18n (region.<codigo>).
export const REGIONES = [
  { codigo: 'br1' },
  { codigo: 'la1' },
  { codigo: 'la2' },
  { codigo: 'na1' },
  { codigo: 'euw1' },
  { codigo: 'eun1' },
  { codigo: 'tr1' },
  { codigo: 'ru' },
  { codigo: 'me1' },
  { codigo: 'kr' },
  { codigo: 'jp1' },
  { codigo: 'oc1' },
  { codigo: 'sg2' },
  { codigo: 'tw2' },
  { codigo: 'vn2' },
] as const

export type CodigoRegion = (typeof REGIONES)[number]['codigo']

export const REGION_POR_DEFECTO: CodigoRegion = 'la2'
const CLAVE_GUARDADA = 'genlol.region'

export function esRegion(valor: unknown): valor is CodigoRegion {
  return REGIONES.some((r) => r.codigo === valor)
}

export function regionGuardada(): CodigoRegion {
  try {
    const valor = localStorage.getItem(CLAVE_GUARDADA)
    return esRegion(valor) ? valor : REGION_POR_DEFECTO
  } catch {
    return REGION_POR_DEFECTO
  }
}

export function guardarRegion(region: CodigoRegion): void {
  try {
    localStorage.setItem(CLAVE_GUARDADA, region)
  } catch {
    // Sin almacenamiento: la región vale solo para esta visita.
  }
}
