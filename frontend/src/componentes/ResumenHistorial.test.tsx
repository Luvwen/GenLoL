import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { partida } from '../test-datos'
import { renderizar } from '../test-utils'
import { ResumenHistorial } from './ResumenHistorial'

const partidas = (victorias: number, derrotas: number) =>
  Array.from({ length: victorias + derrotas }, (_, i) => partida({ id: String(i), gano: i < victorias }))

describe('ResumenHistorial', () => {
  it('V va siempre con --nivel-8 y D con --nivel-1, sea cual sea el % (KAN-85)', () => {
    for (const [v, d] of [[63, 37], [10, 90], [90, 10]]) {
      const { unmount } = renderizar(<ResumenHistorial partidas={partidas(v, d)} />)
      expect(screen.getByText(`${v} V`)).toHaveClass('nivel-8')
      expect(screen.getByText(`${d} D`)).toHaveClass('nivel-1')
      expect(screen.getByText(`${v} V`).closest('dd')).toHaveTextContent(`${v} V · ${d} D`)
      unmount()
    }
  })

  it('con 0 victorias, 0 derrotas o solo Remakes los colores de V y D no cambian (KAN-85)', () => {
    const casos: [ReturnType<typeof partidas>, string, string][] = [
      [partidas(1, 0), '1 V', '0 D'],
      [partidas(0, 3), '0 V', '3 D'],
      [[partida({ estado: 'REMAKE', nota: null, puesto: null })], '0 V', '0 D'],
    ]
    for (const [lista, v, d] of casos) {
      const { unmount } = renderizar(<ResumenHistorial partidas={lista} />)
      expect(screen.getByText(v)).toHaveClass('nivel-8')
      expect(screen.getByText(d)).toHaveClass('nivel-1')
      unmount()
    }
  })

  it('el % de victorias sigue con el color de su nivel, no el de V/D (KAN-85)', () => {
    renderizar(<ResumenHistorial partidas={partidas(10, 90)} />)
    expect(screen.getByText(/^10\s?%$/)).toHaveClass('nivel-1')
    expect(screen.getByText(/^10\s?%$/)).not.toHaveClass('nivel-8')
  })

  it('% de victorias, Nota y Puesto promedio llevan su nivel de la escala (KAN-58)', () => {
    // Nota 9 → nivel 8; puesto 1 → nivel 8; 2 de 2 = 100 % → nivel 8.
    renderizar(<ResumenHistorial partidas={[partida({ id: 'a', gano: true, nota: 9, puesto: 1 }), partida({ id: 'b', gano: true, nota: 9, puesto: 1 })]} />)
    const [, ...valores] = screen.getAllByRole('definition')
    for (const d of valores) expect(d).toHaveClass('nivel-8')
  })

  it('el % de victorias cambia de nivel en el límite: 63 % nivel 6, 65 % nivel 7', () => {
    const { unmount } = renderizar(<ResumenHistorial partidas={partidas(63, 37)} />)
    expect(screen.getByText(/^63\s?%$/)).toHaveClass('nivel-6')
    unmount()
    renderizar(<ResumenHistorial partidas={partidas(65, 35)} />)
    expect(screen.getByText(/^65\s?%$/)).toHaveClass('nivel-7')
  })

  it('sin Nota ni puesto queda "–" sin clase de nivel', () => {
    renderizar(<ResumenHistorial partidas={[partida({ estado: 'REMAKE', nota: null, puesto: null })]} />)
    const valores = screen.getAllByRole('definition')
    expect(valores.slice(1).map((d) => [d.textContent, d.className])).toEqual([
      ['–', ''],
      ['–', ''],
      ['–', ''],
    ])
  })
})
