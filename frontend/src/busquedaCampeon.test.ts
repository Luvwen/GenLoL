import { describe, expect, it } from 'vitest'
import { LARGO_BUSQUEDA, normalizar, ordenarOpciones } from './busquedaCampeon'

const C = (id: number, nombre: string) => ({ id, nombre })
const CATALOGO = [
  C(145, "Kai'Sa"),
  C(161, "Vel'Koz"),
  C(31, "Cho'Gath"),
  C(20, 'Nunu & Willump'),
  C(62, 'Wukong'),
  C(103, 'Ahri'),
  C(84, 'Akali'),
  C(1, 'Annie'),
  C(22, 'Ashe'),
  C(51, 'Caitlyn'),
]
const nombres = (lista: { nombre: string }[]) => lista.map((o) => o.nombre)

describe('normalizar', () => {
  it.each([
    ["Kai'Sa", 'kaisa'],
    ['kaisa', 'kaisa'],
    ["Vel'Koz", 'velkoz'],
    ["Cho'Gath", 'chogath'],
    ['Nunu & Willump', 'nunuwillump'],
    ['Wukong', 'wukong'],
    ['Kaí’Sá', 'kaisa'],
  ])('%s → %s', (texto, esperado) => {
    expect(normalizar(texto)).toBe(esperado)
  })

  it('recorta textos largos y no trata la entrada como expresión regular', () => {
    expect(normalizar('a'.repeat(10_000))).toHaveLength(LARGO_BUSQUEDA)
    for (const raro of ['.*', '(', '', '[', '\\']) expect(() => normalizar(raro)).not.toThrow()
    expect(normalizar('.*')).toBe('')
  })
})

describe('ordenarOpciones', () => {
  it('pone los 5 más jugados en su orden y el resto alfabético, sin duplicados', () => {
    const { masJugados, resto } = ordenarOpciones(CATALOGO, [62, 103, 62, 145, 1, 22, 51], '', 'es')
    expect(nombres(masJugados)).toEqual(['Wukong', 'Ahri', "Kai'Sa", 'Annie', 'Ashe'])
    expect(nombres(resto)).toEqual(['Akali', 'Caitlyn', "Cho'Gath", 'Nunu & Willump', "Vel'Koz"])
    expect(masJugados.length + resto.length).toBe(CATALOGO.length)
  })

  it('con menos de 5 jugados (o ids fuera del catálogo) muestra los que hay', () => {
    const { masJugados, resto } = ordenarOpciones(CATALOGO, [84, 99999], '', 'es')
    expect(nombres(masJugados)).toEqual(['Akali'])
    expect(resto).toHaveLength(CATALOGO.length - 1)
  })

  it('filtra en vivo ignorando mayúsculas, tildes y apóstrofos, en los dos grupos', () => {
    expect(nombres(ordenarOpciones(CATALOGO, [], 'kaisa', 'es').resto)).toEqual(["Kai'Sa"])
    expect(nombres(ordenarOpciones(CATALOGO, [145], 'KAI', 'es').masJugados)).toEqual(["Kai'Sa"])
    expect(nombres(ordenarOpciones(CATALOGO, [], 'nunu willump', 'es').resto)).toEqual(['Nunu & Willump'])
  })

  it('sin coincidencias devuelve listas vacías', () => {
    expect(ordenarOpciones(CATALOGO, [103], 'zzz', 'es')).toEqual({ masJugados: [], resto: [] })
  })
})
