/// <reference types="node" />
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import axe from 'axe-core'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { SelectorIdioma } from './SelectorIdioma'
import { renderizar } from '../test-utils'
import { InsigniaRango, TIERS_RIOT } from './InsigniaRango'

const NOMBRES: Record<(typeof TIERS_RIOT)[number], [string, string, string]> = {
  IRON: ['Hierro', 'Iron', 'hierro'],
  BRONZE: ['Bronce', 'Bronze', 'bronce'],
  SILVER: ['Plata', 'Silver', 'plata'],
  GOLD: ['Oro', 'Gold', 'oro'],
  PLATINUM: ['Platino', 'Platinum', 'platino'],
  EMERALD: ['Esmeralda', 'Emerald', 'esmeralda'],
  DIAMOND: ['Diamante', 'Diamond', 'diamante'],
  MASTER: ['Maestro', 'Master', 'maestro'],
  GRANDMASTER: ['Gran Maestro', 'Grandmaster', 'gran-maestro'],
  CHALLENGER: ['Retador', 'Challenger', 'retador'],
}

function insignia(container: HTMLElement) {
  const elemento = container.querySelector('.insignia-rango')
  if (!elemento) throw new Error('sin insignia')
  return elemento
}

describe('InsigniaRango', () => {
  it.each(TIERS_RIOT)('%s muestra su nombre en ES y EN con su clase de color', async (tier) => {
    const { container } = renderizar(
      <>
        <SelectorIdioma />
        <InsigniaRango tier={tier} division="II" lp={45} />
      </>,
    )
    // La clave esperada va escrita a mano: no se calcula con la función que se prueba.
    const [es, en, clave] = NOMBRES[tier]

    expect(insignia(container)).toHaveClass(`insignia-rango--${clave}`)
    expect(insignia(container)).toHaveTextContent(es)
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(insignia(container)).toHaveTextContent(en)
  })

  it('solo Maestro, Gran Maestro y Retador brillan, y no muestran división', () => {
    for (const tier of TIERS_RIOT) {
      const { container, unmount } = renderizar(<InsigniaRango tier={tier} division="I" lp={120} />)
      const alto = ['MASTER', 'GRANDMASTER', 'CHALLENGER'].includes(tier)

      expect(insignia(container).classList.contains('insignia-rango--brillo')).toBe(alto)
      expect(insignia(container).querySelector('.insignia-rango__tier')?.textContent?.endsWith(' I')).toBe(!alto)
      unmount()
    }
  })

  it('sin rango se ve neutro, sin brillo ni error', () => {
    const { container } = renderizar(<InsigniaRango tier={null} contexto="Flex" />)

    expect(insignia(container)).toHaveClass('insignia-rango--sin-rango')
    expect(insignia(container)).not.toHaveClass('insignia-rango--brillo')
    expect(insignia(container)).toHaveTextContent('Flex Sin rango')
  })

  it('un tier, división o LP desconocidos no rompen ni llegan a la clase', () => {
    const { container, unmount } = renderizar(<InsigniaRango tier={'gold" onmouseover="x' as string} />)
    expect(insignia(container).className).toBe('insignia-rango insignia-rango--sin-rango')
    unmount()

    const otro = renderizar(<InsigniaRango tier="gold" />)
    expect(insignia(otro.container)).toHaveClass('insignia-rango--sin-rango')
    otro.unmount()

    const raro = renderizar(<InsigniaRango tier="GOLD" division="V" lp={-3} />)
    expect(insignia(raro.container)).toHaveTextContent(/^Oro$/)
    raro.unmount()

    const decimal = renderizar(<InsigniaRango tier="GOLD" division="IV" lp={Number.NaN} />)
    expect(insignia(decimal.container)).toHaveTextContent(/^Oro IV$/)
  })

  it('muestra contexto, tier, división y LP como texto legible', () => {
    const { container } = renderizar(<InsigniaRango tier="EMERALD" division="III" lp={7} contexto="Solo/Duo" />)

    expect(insignia(container)).toHaveTextContent('Solo/Duo Esmeralda III 7 LP')
  })

  it('todos los tiers pasan axe juntos', async () => {
    const { container } = renderizar(
      <ul>
        {[...TIERS_RIOT, null].map((tier) => (
          <li key={tier ?? 'sin'}>
            <InsigniaRango tier={tier} division="I" lp={10} />
          </li>
        ))}
      </ul>,
    )

    // El contraste no se puede medir en jsdom: lo cubre el test siguiente con los colores reales.
    const resultado = await axe.run(container, { rules: { 'color-contrast': { enabled: false } } })
    expect(resultado.violations).toEqual([])
  })

  it('el texto de cada insignia tiene contraste >= 4.5:1 con su color', () => {
    // Vitest corre desde frontend/; en tests los ?raw de CSS llegan vacíos.
    const css = readFileSync(resolve('src/index.css'), 'utf8')
    const variable = (nombre: string) => {
      const valor = css.match(new RegExp(`--${nombre}:\\s*(#[0-9a-f]{6});`, 'i'))?.[1]
      if (!valor) throw new Error(`falta --${nombre}`)
      return valor
    }
    const texto = variable('texto-sobre-rango')
    const colores = [
      'hierro',
      'bronce',
      'plata',
      'oro',
      'platino',
      'esmeralda',
      'diamante',
      'maestro',
      'gran-maestro',
      'retador',
      'retador-celeste',
    ]

    for (const color of colores) {
      expect.soft(contraste(texto, variable(`rango-${color}`)), color).toBeGreaterThanOrEqual(4.5)
    }
  })
  it('el contexto (Solo/Duo, Flex) tiene el mismo tono y peso que el tier (KAN-56)', () => {
    const css = readFileSync(resolve('src/index.css'), 'utf8')
    const regla = css.match(/\.insignia-rango__contexto,\s*\.insignia-rango__lp \{([^}]*)\}/)?.[1]
    expect(regla).toBeDefined()
    expect(regla).not.toMatch(/color|font-weight|opacity/)
  })
})

function luminancia(hex: string) {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const v = parseInt(hex.slice(i, i + 2), 16) / 255
    return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

function contraste(a: string, b: string) {
  const [claro, oscuro] = [luminancia(a), luminancia(b)].sort((x, y) => y - x)
  return (claro + 0.05) / (oscuro + 0.05)
}
