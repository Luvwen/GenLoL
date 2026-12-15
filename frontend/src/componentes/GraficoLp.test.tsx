import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { PuntoLp } from '../api/perfiles'
import { renderizar } from '../test-utils'
import { agruparPuntos, geometriaLp, GraficoLp, valorLp } from './GraficoLp'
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

/** Registro en hora local del navegador (los intervalos se miden en esa zona). */
const local = (mes: number, dia: number, hora: number, minuto: number, tier: string, division: string | null, lp: number): PuntoLp => ({
  fecha: new Date(2026, mes - 1, dia, hora, minuto).toISOString(),
  tier,
  division,
  lp,
})

describe('agrupación por período (KAN-77)', () => {
  const SERIE_HORAS = [
    local(11, 5, 10, 5, 'GOLD', 'II', 50),
    local(11, 5, 10, 50, 'GOLD', 'II', 70),
    local(11, 5, 13, 10, 'GOLD', 'I', 5),
    local(11, 6, 10, 20, 'GOLD', 'I', 25),
  ]

  it('24 h: el último registro de cada hora, sin puntos en las horas sin dato', () => {
    const r = agruparPuntos(SERIE_HORAS, 1)
    expect(r.map((p) => p.lp)).toEqual([70, 5, 25])
  })

  it('7 d y 30 d: el último registro de cada día', () => {
    expect(agruparPuntos(SERIE_HORAS, 7).map((p) => p.lp)).toEqual([5, 25])
    expect(agruparPuntos(SERIE_HORAS, 30).map((p) => p.lp)).toEqual([5, 25])
  })

  it('ordena aunque lleguen desordenados y descarta los inválidos', () => {
    const r = agruparPuntos([SERIE_HORAS[3], { ...SERIE_HORAS[0], tier: 'x' }, SERIE_HORAS[2]], 7)
    expect(r.map((p) => p.lp)).toEqual([5, 25])
    expect(agruparPuntos('nada', 1)).toEqual([])
  })
})

describe('tooltip de los puntos (KAN-77)', () => {
  const SERIE_TT = [local(11, 5, 10, 5, 'GOLD', 'II', 50), local(11, 5, 13, 10, 'PLATINUM', 'IV', 5)]

  it('un punto por intervalo con dato y sin tooltip hasta interactuar', () => {
    renderizar(<GraficoLp serie={[...SERIE_TT, local(11, 5, 13, 40, 'PLATINUM', 'IV', 15)]} periodo={1} />)
    expect(screen.getAllByTestId('punto-lp')).toHaveLength(2)
    expect(screen.queryByTestId('tooltip-lp')).toBeNull()
  })

  it('al pasar el mouse muestra tier, división, LP y fecha/hora, y se va al salir', async () => {
    renderizar(<GraficoLp serie={SERIE_TT} periodo={1} />)
    const puntos = screen.getAllByTestId('punto-lp')

    await userEvent.hover(puntos[1])
    const tooltip = screen.getByTestId('tooltip-lp')
    expect(tooltip).toHaveTextContent('Platino IV 5 LP')
    expect(tooltip).toHaveTextContent(/5 nov 2026/)
    expect(tooltip).toHaveTextContent(/13:10/)
    // Posición por CSSOM (permitido por la CSP), nunca con el atributo style del JSX: el JSX no lo trae.
    expect(tooltip.style.left).toMatch(/%$/)

    await userEvent.unhover(puntos[1])
    expect(screen.queryByTestId('tooltip-lp')).toBeNull()
  })

  it('una sola parada de Tab (el punto más reciente) y flechas, Home y End para moverse; Escape cierra', async () => {
    const tres = [local(11, 5, 10, 5, 'GOLD', 'II', 50), local(11, 6, 13, 10, 'GOLD', 'I', 5), local(11, 7, 9, 0, 'PLATINUM', 'IV', 15)]
    renderizar(
      <>
        <GraficoLp serie={tres} periodo={7} />
        <button type="button">después</button>
      </>,
    )
    const puntos = screen.getAllByTestId('punto-lp')
    expect(puntos.map((p) => p.getAttribute('tabindex'))).toEqual(['-1', '-1', '0'])

    await userEvent.tab()
    expect(puntos[2]).toHaveFocus()
    expect(screen.getByTestId('tooltip-lp')).toHaveTextContent('Platino IV 15 LP')
    expect(puntos[2]).toHaveAccessibleName(/Platino IV 15 LP, .*2026/)

    await userEvent.keyboard('{ArrowLeft}')
    expect(puntos[1]).toHaveFocus()
    expect(screen.getByTestId('tooltip-lp')).toHaveTextContent('Oro I 5 LP')
    await userEvent.keyboard('{Home}')
    expect(puntos[0]).toHaveFocus()
    await userEvent.keyboard('{ArrowLeft}')
    expect(puntos[0]).toHaveFocus()
    await userEvent.keyboard('{End}')
    expect(puntos[2]).toHaveFocus()
    await userEvent.keyboard('{Escape}')
    expect(screen.queryByTestId('tooltip-lp')).toBeNull()

    await userEvent.tab()
    expect(screen.getByRole('button', { name: 'después' })).toHaveFocus()
  })

  it('cada punto tiene una zona de impacto de al menos 10 unidades de radio', () => {
    renderizar(<GraficoLp serie={SERIE_TT} periodo={1} />)
    for (const z of screen.getAllByTestId('punto-lp')) expect(Number(z.getAttribute('r'))).toBeGreaterThanOrEqual(10)
  })

  it('sin registros en un período corto lo dice; sin nada en 30 d mantiene el mensaje general', () => {
    const { unmount } = renderizar(<GraficoLp serie={[]} periodo={1} />)
    expect(screen.getByText('Sin registros en este período')).toBeInTheDocument()
    unmount()
    renderizar(<GraficoLp serie={[]} periodo={30} />)
    expect(screen.getByText('Todavía no hay registros de rango en esta cola.')).toBeInTheDocument()
  })
})

describe('GraficoLp', () => {
  it('dibuja la línea, las marcas y una alternativa textual', () => {
    renderizar(<GraficoLp serie={SERIE} />)

    expect(screen.getAllByTestId('marca-division')).toHaveLength(2)
    expect(screen.getByTestId('marca-pico')).toBeInTheDocument()
    expect(screen.getAllByTestId('punto-lp')).toHaveLength(4)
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
