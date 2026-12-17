/** Id numérico de campeón válido (1 a 10 dígitos, sin ceros a la izquierda). */
export const esIdCampeon = (valor: string): boolean => /^[1-9]\d{0,9}$/.test(valor)
