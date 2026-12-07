import { afterEach, describe, expect, it, vi } from 'vitest'
import { borrarRecientes, CLAVE_RECIENTES, guardarReciente, leerRecientes, MAXIMO_RECIENTES, type Reciente } from './recientes'

const reciente = (n: number): Reciente => ({ region: 'la2', nombre: `Jugador ${n}`, tag: 'LAS' })
const guardado = () => localStorage.getItem(CLAVE_RECIENTES)

describe('búsquedas recientes', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('guarda sin duplicados y respeta el tope de 10', () => {
    for (let n = 1; n <= 12; n++) guardarReciente(reciente(n))
    guardarReciente(reciente(12))
    guardarReciente({ region: 'la2', nombre: 'jugador 12', tag: 'las' })

    const recientes = leerRecientes()
    expect(recientes).toHaveLength(MAXIMO_RECIENTES)
    expect(recientes.filter((r) => r.nombre.toLowerCase() === 'jugador 12')).toHaveLength(1)
  })

  it('la más reciente va primero y una repetida sube al primer lugar', () => {
    guardarReciente(reciente(1))
    guardarReciente(reciente(2))
    guardarReciente(reciente(3))
    guardarReciente(reciente(1))

    expect(leerRecientes().map((r) => r.nombre)).toEqual(['Jugador 1', 'Jugador 3', 'Jugador 2'])
  })

  it('distingue la misma cuenta en otra región', () => {
    guardarReciente(reciente(1))
    guardarReciente({ ...reciente(1), region: 'na1' })

    expect(leerRecientes()).toHaveLength(2)
  })

  it.each([
    ['JSON roto', '{'],
    ['no es una lista', '{"region":"la2"}'],
    ['lista de números', '[1]'],
    ['HTML', '[{"region":"la2","nombre":"<script>alert(1)</script>","tag":"LAS"}]'],
    ['región inventada', '[{"region":"xx9","nombre":"Jugador Uno","tag":"LAS"}]'],
    ['nombre demasiado largo', `[{"region":"la2","nombre":"${'a'.repeat(17)}","tag":"LAS"}]`],
    ['TAG demasiado largo', '[{"region":"la2","nombre":"Jugador Uno","tag":"ABCDEF"}]'],
  ])('descarta el contenido inválido (%s)', (_caso, crudo) => {
    localStorage.setItem(CLAVE_RECIENTES, crudo)

    expect(leerRecientes()).toEqual([])
  })

  it('conserva las entradas válidas y descarta las otras', () => {
    localStorage.setItem(CLAVE_RECIENTES, JSON.stringify([null, reciente(1), { nombre: 'x' }, reciente(2)]))

    expect(leerRecientes()).toEqual([reciente(1), reciente(2)])
  })

  it('con 10.000 entradas lee solo las 10 primeras y al guardar recorta', () => {
    localStorage.setItem(CLAVE_RECIENTES, JSON.stringify(Array.from({ length: 10_000 }, (_, i) => reciente(100 + i))))

    expect(leerRecientes()).toHaveLength(MAXIMO_RECIENTES)
    guardarReciente(reciente(1))
    expect(JSON.parse(guardado()!)).toHaveLength(MAXIMO_RECIENTES)
  })

  it('sin localStorage no falla: lee vacío y guardar o borrar no hacen nada', () => {
    const fallo = () => {
      throw new DOMException('bloqueado', 'SecurityError')
    }
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(fallo)
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(fallo)
    vi.spyOn(Storage.prototype, 'removeItem').mockImplementation(fallo)

    expect(leerRecientes()).toEqual([])
    expect(() => guardarReciente(reciente(1))).not.toThrow()
    expect(() => borrarRecientes()).not.toThrow()
  })

  it('no guarda una entrada inválida', () => {
    guardarReciente({ region: 'la2', nombre: 'x', tag: 'LAS' })

    expect(guardado()).toBeNull()
  })

  it('borrar vacía la clave', () => {
    guardarReciente(reciente(1))
    borrarRecientes()

    expect(guardado()).toBeNull()
  })
})
