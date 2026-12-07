/// <reference types="node" />
import { screen } from '@testing-library/react'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import type { Rango } from '../api/perfiles'
import { perfil } from '../test-datos'
import { renderizar } from '../test-utils'
import { TarjetaRango } from './TarjetaRango'

const SOLO = { id: 420, nombre: 'Ranked Solo/Duo', evaluable: true }
const rango = (cambios: Partial<Rango>): Rango => ({
  cola: SOLO,
  tier: 'GOLD',
  division: 'II',
  lp: 45,
  victorias: 20,
  derrotas: 15,
  registradoEn: '',
  ...cambios,
})
const filas = () => document.querySelectorAll('.tarjeta-rango__fila')

describe('TarjetaRango', () => {
  it('Oro II 45 LP con 20V/15D: emblema de Oro, tier y LP, V/D y 57 % con el color de su nivel', () => {
    renderizar(<TarjetaRango perfil={perfil({ rangos: [rango({})] })} />)

    const emblema = screen.getByRole('img', { name: 'Emblema de Oro' })
    expect(emblema).toHaveAttribute('src', '/emblemas/oro.webp')
    expect(filas()[0]).toHaveTextContent('Solo/DuoOro II45 LP20 V · 15 D57 % de victorias')
    // 57,1 % → tramo 52–58 → nivel 5.
    expect(screen.getByText('57 % de victorias')).toHaveClass('nivel-5')
  })

  it('no muestra el título "Rango por cola", pero la sección tiene nombre accesible', () => {
    renderizar(<TarjetaRango perfil={perfil({ rangos: [rango({})] })} />)
    expect(screen.queryByRole('heading', { name: 'Rango por cola' })).toBeNull()
    expect(screen.getByRole('region', { name: 'Rango por cola' })).toBeInTheDocument()
  })

  it('cada tier usa su emblema de la lista cerrada; de Maestro para arriba sin división', () => {
    renderizar(<TarjetaRango perfil={perfil({ rangos: [rango({ tier: 'GRANDMASTER', division: 'I', lp: 310 })] })} />)
    expect(screen.getByRole('img', { name: 'Emblema de Gran Maestro' })).toHaveAttribute('src', '/emblemas/gran-maestro.webp')
    expect(filas()[0]).toHaveTextContent('Solo/DuoGran Maestro310 LP')
  })

  it('sin rango (o con un tier desconocido): emblema gris decorativo, "Sin rango" y sin winrate', () => {
    renderizar(<TarjetaRango perfil={perfil({ rangos: [rango({ tier: '../x' })] })} />)
    for (const fila of filas()) {
      expect(fila).toHaveTextContent('Sin rango')
      expect(fila).not.toHaveTextContent('victorias')
      const emblema = fila.querySelector('img')!
      expect(emblema).toHaveClass('tarjeta-rango__emblema--sin-rango')
      expect(emblema).toHaveAttribute('alt', '')
      expect(emblema.getAttribute('src')).toBe('/emblemas/hierro.webp')
    }
    expect(filas()[1]).toHaveTextContent('Flex')
  })

  it('sin estilos inline (CSP style-src self)', () => {
    renderizar(<TarjetaRango perfil={perfil({ rangos: [rango({})] })} />)
    expect(document.querySelector('[style]')).toBeNull()
  })
})

describe('contraste de Solo/Duo y Flex (KAN-56)', () => {
  const css = readFileSync(resolve('src/index.css'), 'utf8')
  const variable = (nombre: string): string => {
    const valor = css.match(new RegExp(`--${nombre}:\\s*([^;]+);`))?.[1].trim()
    if (!valor) throw new Error(`falta --${nombre}`)
    return valor
  }
  const colorDe = (selector: string) => {
    const regla = css.match(new RegExp(`${selector.replace(/[.[\]'=]/g, '\\$&')} \\{([^}]*)\\}`))?.[1] ?? ''
    return regla.match(/(?:^|\n)\s*color: var\(--([\w-]+)\)/)?.[1]
  }

  it.each([
    ['etiqueta de cola de la tarjeta', '.tarjeta-rango__cola'],
    ['opción inactiva del selector', '.lateral__opcion'],
  ])('%s: ≥ 4,5:1 sobre --superficie y --superficie-alta', (_, selector) => {
    const color = colorDe(selector)
    expect(color).toBeDefined()
    for (const fondo of ['superficie', 'superficie-alta']) {
      expect(contraste(variable(color!), variable(fondo))).toBeGreaterThanOrEqual(4.5)
    }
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
