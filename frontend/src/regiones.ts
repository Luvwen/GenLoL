// Regiones (plataformas) de Riot que soporta la API. Lista cerrada: coincide con Plataforma.java.
export const REGIONES = [
  { codigo: 'br1', nombre: 'BR' },
  { codigo: 'la1', nombre: 'LAN' },
  { codigo: 'la2', nombre: 'LAS' },
  { codigo: 'na1', nombre: 'NA' },
  { codigo: 'euw1', nombre: 'EUW' },
  { codigo: 'eun1', nombre: 'EUNE' },
  { codigo: 'tr1', nombre: 'TR' },
  { codigo: 'ru', nombre: 'RU' },
  { codigo: 'me1', nombre: 'ME' },
  { codigo: 'kr', nombre: 'KR' },
  { codigo: 'jp1', nombre: 'JP' },
  { codigo: 'oc1', nombre: 'OCE' },
  { codigo: 'sg2', nombre: 'SG' },
  { codigo: 'tw2', nombre: 'TW' },
  { codigo: 'vn2', nombre: 'VN' },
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
