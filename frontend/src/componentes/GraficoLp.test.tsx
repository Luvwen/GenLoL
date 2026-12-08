import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { PuntoLp } from '../api/perfiles'
import { renderizar } from '../test-utils'
import { geometriaLp, GraficoLp, valorLp } from './GraficoLp'
import { SelectorIdioma } from './SelectorIdioma'

const punto = (dia: number, tier: string, division: string | null, lp: number): PuntoLp => ({
  fecha: `2026-11-${String(dia).padStart(2, '0')}T12:00:00Z`,
  tier,
  division,
  lp,
})

const SERIE = [
  punto(1, 'GOLD', 'II', 60),
  punto(5, 'GOLD', 'I', 10),
  punto(10, 'GOLD', 'I', 90),
  punto(15, 'GOLD', 'II', 70),
]

describe('valor de LP', () => {
  it('ordena tiers y divisiones en una sola escala; de Maestro para arriba solo cuenta el LP', () => {
    expect(valorLp('IRON', 'IV', 0)).toBe(0)
    expect(valorLp('GOLD', 'I', 10)).toBeGreaterThan(valorLp('GOLD', 'II', 99)!)
    expect(valorLp('PLATINUM', 'IV', 0)).toBeGreaterThan(valorLp('GOLD', 'I', 99)!)
    expect(valorLp('MASTER', null, 0)).toBeGreaterThan(valorLp('DIAMOND', 'I', 99)!)
    expect(valorLp('CHALLENGER', null, 900)).toBe(valorLp('MASTER', null, 900))
  })

  it('un punto inválido no tiene valor', () => {
    expect(valorLp('gold', 'I', 10)).toBeNull()
    expect(valorLp('GOLD', 'V', 10)).toBeNull()
    expect(valorLp('GOLD', 'I', -1)).toBeNull()
    expect(valorLp('GOLD', 'I', 1.5)).toBeNull()
    expect(valorLp('GOLD', 'I', Number.NaN)).toBeNull()
  })
})

describe('geometría del gráfico de LP', () => {
  it('ubica los puntos por fecha y valor dentro del lienzo, con coordenadas finitas', () => {
    const g = geometriaLp(SERIE)!

    expect(g.puntos).toHaveLength(4)
    expect(g.puntos[0].x).toBe(10)
    expect(g.puntos[3].x).toBe(310)
    // El más alto (Oro I 90) queda arriba; el más bajo (Oro II 60), abajo.
    expect(g.puntos[2].y).toBe(10)
    expect(g.puntos[0].y).toBe(110)
    for (const p of g.puntos) {
      expect(Number.isFinite(p.x) && Number.isFinite(p.y)).toBe(true)
    }
    expect(g.linea.split(' ')).toHaveLength(4)
  })

  it('marca los cambios de división (subida y bajada) y el pico', () => {
    const g = geometriaLp(SERIE)!

    expect(g.divisiones.map((m) => [m.punto.division, m.sube])).toEqual([
      ['I', true],
      ['II', false],
    ])
    expect(g.pico.punto).toMatchObject({ tier: 'GOLD', division: 'I', lp: 90 })
  })

  it('sin puntos válidos no hay gráfico', () => {
    expect(geometriaLp([])).toBeNull()
    expect(geometriaLp([{ fecha: 'ayer', tier: 'GOLD', division: 'I', lp: 5 }])).toBeNull()
    expect(geometriaLp('no es una lista')).toBeNull()
    expect(geometriaLp(null)).toBeNull()
  })

  it('con un solo punto válido queda un punto al centro, sin NaN (KAN-56)', () => {
    for (const serie of [[punto(1, 'GOLD', 'I', 10)], [punto(1, 'GOLD', 'I', 10), { fecha: 'ayer', tier: 'GOLD', division: 'I', lp: 5 }]]) {
      const g = geometriaLp(serie)!
      expect(g.puntos).toEqual([{ x: 160, y: 60 }])
      expect(g.linea).toBe('160,60')
      expect(g.divisiones).toEqual([])
      expect(g.pico.punto).toMatchObject({ tier: 'GOLD', division: 'I', lp: 10 })
    }
  })

  it('descarta puntos inválidos y ordena por fecha', () => {
    const g = geometriaLp([punto(9, 'GOLD', 'I', 50), { ...punto(3, 'GOLD', 'I', 5), tier: '<script>' }, punto(2, 'GOLD', 'II', 20)])!
    expect(g.validos.map((p) => p.lp)).toEqual([20, 50])
  })

  it('de Gran Maestro a Maestro con más LP es bajada; con cambio de tier decide el tier', () => {
    const g = geometriaLp([punto(1, 'GRANDMASTER', null, 300), punto(2, 'MASTER', null, 350), punto(3, 'GRANDMASTER', null, 340)])!
    expect(g.divisiones.map((m) => m.sube)).toEqual([false, true])
  })

  it('una serie plana o con la misma fecha queda centrada, sin dividir por cero', () => {
    const g = geometriaLp([punto(1, 'GOLD', 'I', 10), { ...punto(1, 'GOLD', 'I', 10) }])!
    expect(g.puntos.map((p) => p.y)).toEqual([60, 60])
    expect(g.puntos.map((p) => p.x)).toEqual([10, 310])
  })
})

describe('GraficoLp', () => {
  it('dibuja la línea, las marcas y una alternativa textual', () => {
    renderizar(<GraficoLp serie={SERIE} />)

    expect(screen.getAllByTestId('marca-division')).toHaveLength(2)
    expect(screen.getByTestId('marca-pico')).toBeInTheDocument()
    expect(document.querySelector('svg')).toHaveAttribute('aria-hidden', 'true')
    const figura = screen.getByRole('figure')
    expect(figura).toHaveAccessibleName('De Oro II 60 LP a Oro II 70 LP. Pico: Oro I 90 LP. 2 cambios de división.')
    // Sin estilos inline: la CSP (style-src 'self') los bloquearía.
    expect(document.querySelector('[style]')).toBeNull()
  })

  it('con un solo registro muestra el punto con el LP actual', () => {
    renderizar(<GraficoLp serie={[punto(1, 'GOLD', 'I', 10)]} />)
    expect(screen.getByTestId('marca-pico')).toHaveAttribute('cx', '160')
    expect(screen.getByRole('figure')).toHaveAccessibleName('De Oro I 10 LP a Oro I 10 LP. Pico: Oro I 10 LP. Sin cambios de división.')
    expect(document.querySelector('svg')?.innerHTML).not.toMatch(/NaN|Infinity/)
  })

  it('sin registros dice que todavía no hay datos', () => {
    renderizar(<GraficoLp serie={[]} />)
    expect(screen.getByText('Todavía no hay registros de rango en esta cola.')).toBeInTheDocument()
    expect(document.querySelector('svg')).toBeNull()
  })

  it('el texto cambia a inglés', async () => {
    renderizar(
      <>
        <SelectorIdioma />
        <GraficoLp serie={SERIE} />
      </>,
    )
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(screen.getByRole('figure')).toHaveAccessibleName('From Gold II 60 LP to Gold II 70 LP. Peak: Gold I 90 LP. 2 division changes.')
  })
})
