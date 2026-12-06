import type { Idioma } from './i18n/idioma'

export const formatoNota = (nota: number, idioma: Idioma) =>
  new Intl.NumberFormat(idioma, { minimumFractionDigits: 1, maximumFractionDigits: 1 }).format(nota)

export const formatoFecha = (iso: string, idioma: Idioma) =>
  new Intl.DateTimeFormat(idioma, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso))

export const formatoNumero = (valor: number, idioma: Idioma, decimales = 0) =>
  new Intl.NumberFormat(idioma, { minimumFractionDigits: decimales, maximumFractionDigits: decimales }).format(valor)

export const formatoPorcentaje = (fraccion: number, idioma: Idioma) =>
  new Intl.NumberFormat(idioma, { style: 'percent', maximumFractionDigits: 0 }).format(fraccion)

export const formatoDuracion = (segundos: number) => {
  const m = Math.floor(segundos / 60)
  const s = segundos % 60
  return `${m}:${String(s).padStart(2, '0')}`
}
