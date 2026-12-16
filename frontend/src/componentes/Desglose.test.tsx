import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { MetricaDesglose } from '../api/partidas'
import { renderizar } from '../test-utils'
import { Desglose, DesgloseVsTier } from './Desglose'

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

  it('el Desglose clásico no deja NaN en los estilos con valores nulos o cero', () => {
    const { container } = renderizar(
      <Desglose metricas={[{ metrica: 'KDA', valor: NaN, referencia: 0 }, { metrica: 'VISION', valor: 0, referencia: 0 }]} />,
    )
    expect(container.innerHTML).not.toContain('NaN')
  })
})

const NOMBRES = ['KDA', 'PARTICIPACION_KILLS', 'PORCENTAJE_DANO', 'ORO_POR_MINUTO', 'CS_POR_MINUTO', 'VISION', 'OBJETIVOS'] as const
const siete = (valor = 2) => NOMBRES.map((metrica) => ({ metrica, valor, referencia: 1 }))
const promedios = (respaldo: boolean, promedio = 3) => NOMBRES.map((metrica) => ({ metrica, promedio, respaldo }))

describe('DesgloseVsTier', () => {
  it('muestra las 7 métricas con la barra del jugador y la del promedio del tier y Rol', () => {
    renderizar(<DesgloseVsTier metricas={siete()} benchmark={{ tier: 'GOLD', metricas: promedios(false) }} rol="JUNGLE" />)

    expect(screen.getAllByRole('img')).toHaveLength(7)
    expect(screen.getByRole('img', { name: 'KDA: 2,0 · promedio Oro 3,0' })).toBeInTheDocument()
    expect(screen.getByText('Promedio Oro · Jungla')).toBeInTheDocument()
    expect(screen.getByText('Vos')).toBeInTheDocument()
    expect(screen.queryByText('Promedio global del rol')).not.toBeInTheDocument()
  })

  it('indica el promedio global del Rol cuando el tier no tiene muestras', () => {
    renderizar(<DesgloseVsTier metricas={siete()} benchmark={{ tier: null, metricas: promedios(true) }} rol="TOP" />)

    expect(screen.getByText('Promedio global del rol')).toBeInTheDocument()
    expect(screen.getByRole('img', { name: 'KDA: 2,0 · promedio global del rol 3,0' })).toBeInTheDocument()
  })

  it('una sola métrica en respaldo marca esa barra y muestra ambas leyendas', () => {
    const metricas = promedios(false)
    metricas[5] = { ...metricas[5], respaldo: true }
    renderizar(<DesgloseVsTier metricas={siete()} benchmark={{ tier: 'GOLD', metricas }} rol="TOP" />)

    expect(screen.getByText('Promedio Oro · Top')).toBeInTheDocument()
    expect(screen.getByText('Promedio global del rol')).toBeInTheDocument()
    expect(screen.getByRole('img', { name: 'Puntaje de visión: 2 · promedio global del rol 3' })).toBeInTheDocument()
  })

  it('sin benchmark muestra solo al jugador', () => {
    renderizar(<DesgloseVsTier metricas={siete()} benchmark={null} rol="TOP" />)

    expect(screen.getByText('Sin promedio de referencia')).toBeInTheDocument()
    expect(screen.getByRole('img', { name: 'KDA: 2,0 · sin promedio de referencia' })).toBeInTheDocument()
  })

  it('valores nulos, cero, NaN o sin benchmark muestran "—" y nunca NaN en los estilos', () => {
    const metricas = [
      { metrica: 'KDA', valor: NaN, referencia: 1 },
      { metrica: 'PARTICIPACION_KILLS', valor: null as unknown as number, referencia: 1 },
      { metrica: 'PORCENTAJE_DANO', valor: 0, referencia: 1 },
      { metrica: 'ORO_POR_MINUTO', valor: 5, referencia: 1 },
      { metrica: 'CS_POR_MINUTO', valor: 5, referencia: 1 },
    ]
    const benchmark = {
      tier: 'GOLD',
      metricas: [
        { metrica: 'KDA' as const, promedio: NaN, respaldo: false },
        { metrica: 'PARTICIPACION_KILLS' as const, promedio: NaN, respaldo: false },
        { metrica: 'PORCENTAJE_DANO' as const, promedio: 0, respaldo: false },
        { metrica: 'ORO_POR_MINUTO' as const, promedio: Infinity, respaldo: false },
      ],
    }
    const { container } = renderizar(<DesgloseVsTier metricas={metricas} benchmark={benchmark} rol="TOP" />)

    expect(container.innerHTML).not.toMatch(/NaN|Infinity/)
    expect(screen.getByRole('img', { name: 'KDA: sin datos · promedio sin datos' })).toBeInTheDocument()
    expect(screen.getAllByText('—').length).toBeGreaterThanOrEqual(5)
    for (const el of container.querySelectorAll<HTMLElement>('[style]')) expect(el.style.height).toMatch(/^\d+(\.\d+)?%$/)
  })

  it('un promedio real de 0 es válido: se muestra "0" y las alturas con tope 0 son 0%', () => {
    const metricas = [{ metrica: 'VISION', valor: 0, referencia: 1 }]
    const benchmark = { tier: 'GOLD', metricas: [{ metrica: 'VISION' as const, promedio: 0, respaldo: false }] }
    const { container } = renderizar(<DesgloseVsTier metricas={metricas} benchmark={benchmark} rol="TOP" />)

    expect(container.innerHTML).not.toMatch(/NaN|Infinity/)
    expect(screen.getByRole('img', { name: 'Puntaje de visión: 0 · promedio Oro 0' })).toBeInTheDocument()
    expect(screen.getAllByText('0').length).toBeGreaterThanOrEqual(2)
    for (const el of container.querySelectorAll<HTMLElement>('[style]')) expect(el.style.height).toBe('0%')
  })
})
