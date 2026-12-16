import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import axe from 'axe-core'
import { describe, expect, it } from 'vitest'
import type { Rasgo, Rasgos } from '../api/partidas'
import { renderizar } from '../test-utils'
import { RasgosEstilo } from './RasgosEstilo'
import { SelectorIdioma } from './SelectorIdioma'

const rasgo = (codigo: string, diferenciaPorcentual: number): Rasgo => ({
  rasgo: codigo,
  valor: 1,
  media: 1,
  diferenciaPorcentual,
  muestra: 30,
})

const clasificado = (fortalezas: Rasgo[], puntosDebiles: Rasgo[]): Rasgos => ({ estado: 'CLASIFICADO', fortalezas, puntosDebiles })

const lado = (nombre: RegExp) => screen.getByRole('heading', { name: nombre }).parentElement!

describe('rasgos de estilo', () => {
  it('los rasgos destacados son chips con el nombre y la comparación con la media del personaje y Rol', () => {
    const { container } = renderizar(<RasgosEstilo rasgos={clasificado([rasgo('CS_10', 41.6)], [rasgo('MUERTES', -92)])} />)

    const chips = container.querySelectorAll('li.rasgos__item')
    expect(chips).toHaveLength(2)
    expect(chips[0]).toHaveTextContent('CS a los 10 minutos42 % más que la media')
    expect(screen.getByText(/media de los jugadores de este personaje en el mismo Rol/)).toBeInTheDocument()
  })

  it('el texto del servidor nunca se interpreta como HTML', () => {
    const { container } = renderizar(<RasgosEstilo rasgos={clasificado([rasgo('<img src=x onerror=alert(1)>', 10)], [])} />)
    expect(container.querySelector('img')).toBeNull()
  })

  it('muestra Fortalezas y Puntos débiles con su nombre y su diferencia', () => {
    renderizar(<RasgosEstilo rasgos={clasificado([rasgo('CS_10', 41.6), rasgo('VISION_COLOCADA', 30)], [rasgo('PRESION_TEMPRANA', -55)])} />)

    const fortalezas = within(lado(/Fortalezas/))
    expect(fortalezas.getAllByRole('listitem')).toHaveLength(2)
    expect(fortalezas.getByText('CS a los 10 minutos')).toBeInTheDocument()
    expect(fortalezas.getByText('42 % más que la media')).toBeInTheDocument()
    const debiles = within(lado(/Puntos débiles/))
    expect(debiles.getByText('Presión temprana')).toBeInTheDocument()
    expect(debiles.getByText('55 % menos que la media')).toBeInTheDocument()
  })

  it('"muere poco" se lee por las muertes: −92 % es morir un 92 % más y +40 % un 40 % menos', () => {
    renderizar(<RasgosEstilo rasgos={clasificado([rasgo('MUERTES', 40)], [])} />)
    expect(screen.getByText('muere un 40 % menos que la media')).toBeInTheDocument()

    renderizar(<RasgosEstilo rasgos={clasificado([], [rasgo('MUERTES', -92)])} />)
    expect(screen.getByText('muere un 92 % más que la media')).toBeInTheDocument()
    expect(screen.queryByText(/−92|-92/)).not.toBeInTheDocument()
  })

  it('un lado vacío dice que no hay ninguno destacado', () => {
    renderizar(<RasgosEstilo rasgos={clasificado([rasgo('CS_10', 50)], [])} />)
    expect(within(lado(/Puntos débiles/)).getByText('Ninguno destacado.')).toBeInTheDocument()
  })

  it('clasificado sin nada que se aleje de la media muestra el mensaje de vacío', () => {
    renderizar(<RasgosEstilo rasgos={clasificado([], [])} />)
    expect(screen.getByText('Sin rasgos destacados frente a la media.')).toBeInTheDocument()
    expect(screen.queryByRole('list')).not.toBeInTheDocument()
  })

  it('sin datos muestra que no alcanzan', () => {
    renderizar(<RasgosEstilo rasgos={{ estado: 'SIN_DATOS', fortalezas: [], puntosDebiles: [] }} />)
    expect(screen.getByText('Datos insuficientes para mostrar rasgos.')).toBeInTheDocument()
  })

  it('un rasgo desconocido se nombra con un texto local, sin mostrar lo que manda el servidor', () => {
    renderizar(<RasgosEstilo rasgos={clasificado([rasgo('<img src=x onerror=alert(1)>', 35)], [])} />)
    expect(screen.getByText('Otro rasgo')).toBeInTheDocument()
    expect(screen.queryByText(/onerror/)).not.toBeInTheDocument()
    expect(screen.getByText('35 % mejor que la media')).toBeInTheDocument()
    expect(document.querySelector('img')).toBeNull()
  })

  it('cambia de idioma en caliente', async () => {
    renderizar(
      <>
        <SelectorIdioma />
        <RasgosEstilo rasgos={clasificado([rasgo('CS_10', 50)], [rasgo('MUERTES', -92)])} />
      </>,
    )
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))

    expect(screen.getByRole('heading', { name: /Strengths/ })).toBeInTheDocument()
    expect(screen.getByText('CS at 10 minutes')).toBeInTheDocument()
    expect(screen.getByText('dies 92% more than average')).toBeInTheDocument()
  })

  it('los lados se distinguen por texto e icono, no solo por color', () => {
    renderizar(<RasgosEstilo rasgos={clasificado([rasgo('CS_10', 50)], [rasgo('MUERTES', -40)])} />)

    expect(screen.getByRole('heading', { name: 'Fortalezas' })).toHaveTextContent('▲')
    expect(screen.getByRole('heading', { name: 'Puntos débiles' })).toHaveTextContent('▼')
    // El texto completo llega al lector de pantalla: nombre y diferencia, sin depender del color.
    expect(screen.getByText('Muere poco')).toBeInTheDocument()
    expect(screen.getByText('muere un 40 % más que la media')).toBeInTheDocument()
  })

  it('pasa axe con los dos lados', async () => {
    // El contraste no se mide en jsdom: lo cubre el axe de Playwright (E2E) sobre el navegador real.
    const { container } = renderizar(<RasgosEstilo rasgos={clasificado([rasgo('CS_10', 50)], [rasgo('MUERTES', -40)])} />)
    const resultado = await axe.run(container, { rules: { 'color-contrast': { enabled: false } } })
    expect(resultado.violations).toEqual([])
  })
})
