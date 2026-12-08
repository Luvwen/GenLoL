import { describe, expect, it } from 'vitest'
import { parsearRiotId, riotIdDeRuta, riotIdEnRuta } from './riotId'

describe('Riot ID', () => {
  it('acepta Nombre#TAG con las reglas del backend y normaliza espacios', () => {
    expect(parsearRiotId('  Faker   Jr #KR1 ')).toEqual({ nombre: 'Faker Jr', etiqueta: 'KR1' })
    expect(parsearRiotId('Ñandú.x_1#ÁB12')).toEqual({ nombre: 'Ñandú.x_1', etiqueta: 'ÁB12' })
  })

  it('rechaza formatos inválidos', () => {
    for (const malo of ['', 'SinTag', 'ab#123', 'Nombre#12', 'Nombre#123456', 'a#b#c', 'Nom-bre#TAG', 'Nombre#T-G1', 'x'.repeat(17) + '#TAG']) {
      expect(parsearRiotId(malo), malo).toBeNull()
    }
  })

  it('ida y vuelta por la URL corta en el último guion', () => {
    const id = { nombre: 'Mi Nombre', etiqueta: 'LAS' }
    expect(riotIdEnRuta(id)).toBe('Mi Nombre-LAS')
    expect(riotIdDeRuta('Mi Nombre-LAS')).toEqual(id)
    expect(riotIdDeRuta('SinGuion')).toBeNull()
  })
})
