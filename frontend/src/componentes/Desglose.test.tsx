import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { MetricaDesglose } from '../api/partidas'
import { renderizar } from '../test-utils'
import { Desglose } from './Desglose'

describe('Desglose', () => {
  it('ordena por la Fórmula sin mutar las métricas que recibe (KAN-65)', () => {
    const metricas: MetricaDesglose[] = Object.freeze([
      Object.freeze({ metrica: 'VISION', valor: 18, referencia: 24 }),
      Object.freeze({ metrica: 'KDA', valor: 4.2, referencia: 2.6 }),
      Object.freeze({ metrica: 'NUEVA_METRICA', valor: 1, referencia: 1 }),
    ]) as MetricaDesglose[]

    // Congeladas: ordenar en el lugar lanzaría TypeError.
    renderizar(<Desglose metricas={metricas} />)

    const nombres = screen.getAllByRole('term').map((dt) => dt.textContent)
    expect(nombres).toEqual(['KDA', 'Puntaje de visión', 'NUEVA_METRICA'])
    expect(metricas.map((m) => m.metrica)).toEqual(['VISION', 'KDA', 'NUEVA_METRICA'])
  })
})
