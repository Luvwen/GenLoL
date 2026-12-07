import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { partida } from '../test-datos'
import { renderizar } from '../test-utils'
import { ResumenHistorial } from './ResumenHistorial'

const partidas = (victorias: number, derrotas: number) =>
  Array.from({ length: victorias + derrotas }, (_, i) => partida({ id: String(i), gano: i < victorias }))

describe('ResumenHistorial', () => {
  it('V/D lleva la clase del nivel del % de victorias (63 % → nivel 6)', () => {
    // 63 de 100 = 63 %: tramo 58–65.
    renderizar(<ResumenHistorial partidas={partidas(63, 37)} />)
    expect(screen.getByText('63 V · 37 D')).toHaveClass('nivel-6')
  })

  it('una sola Partida colorea igual y solo Remakes queda sin clase de nivel', () => {
    const { unmount } = renderizar(<ResumenHistorial partidas={partidas(1, 0)} />)
    expect(screen.getByText('1 V · 0 D')).toHaveClass('nivel-8')
    unmount()
    renderizar(<ResumenHistorial partidas={[partida({ estado: 'REMAKE', nota: null, puesto: null })]} />)
    expect(screen.getByText('0 V · 0 D').className).not.toMatch(/nivel-/)
  })
})
