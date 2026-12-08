import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { renderizar } from '../test-utils'
import { ComboCampeon } from './ComboCampeon'
import { SelectorIdioma } from './SelectorIdioma'

const OPCIONES = [
  { id: 145, nombre: "Kai'Sa" },
  { id: 103, nombre: 'Ahri' },
  { id: 84, nombre: 'Akali' },
  { id: 62, nombre: 'Wukong' },
]

function Combo({ inicial, onCambio = () => {} }: { inicial?: number; onCambio?: (id: number | undefined) => void }) {
  const [valor, setValor] = useState(inicial)
  return (
    <ComboCampeon
      valor={valor}
      opciones={OPCIONES}
      masJugados={[62]}
      onCambio={(id) => {
        setValor(id)
        onCambio(id)
      }}
    />
  )
}

const campo = () => screen.getByRole('combobox', { name: 'Campeón' })
const opciones = () => within(screen.getByRole('listbox')).getAllByRole('option').map((o) => o.textContent)

describe('ComboCampeon', () => {
  it('tiene los roles y atributos ARIA del patrón combobox + listbox', async () => {
    renderizar(<Combo />)
    expect(campo()).toHaveAttribute('aria-expanded', 'false')
    expect(campo()).toHaveAttribute('aria-autocomplete', 'list')
    expect(screen.queryByRole('listbox')).toBeNull()

    await userEvent.click(campo())

    expect(campo()).toHaveAttribute('aria-expanded', 'true')
    const lista = screen.getByRole('listbox')
    expect(campo()).toHaveAttribute('aria-controls', lista.id)
    expect(campo()).toHaveAttribute('aria-activedescendant', screen.getByRole('option', { name: 'Todos' }).id)
    expect(within(lista).getByRole('group', { name: 'Más jugados' })).toHaveTextContent('Wukong')
  })

  it('"Todos" arriba, después los más jugados y el resto alfabético', async () => {
    renderizar(<Combo />)
    await userEvent.click(campo())
    expect(opciones()).toEqual(['Todos', 'Wukong', 'Ahri', 'Akali', "Kai'Sa"])
  })

  it('escribir "kaisa" encuentra Kai\'Sa y anuncia la cantidad, sin pedir nada a la red', async () => {
    const red = vi.fn()
    vi.stubGlobal('fetch', red)
    renderizar(<Combo />)
    await userEvent.type(campo(), 'kaisa')
    expect(opciones()).toEqual(["Kai'Sa"])
    expect(screen.getByRole('status')).toHaveTextContent('1 campeón')
    expect(red).not.toHaveBeenCalled()
    vi.unstubAllGlobals()
  })

  it('sin coincidencias muestra un mensaje', async () => {
    renderizar(<Combo />)
    await userEvent.type(campo(), 'zzz')
    expect(screen.getByRole('listbox')).toHaveTextContent('Ningún campeón coincide con la búsqueda.')
    expect(screen.queryAllByRole('option')).toHaveLength(0)
  })

  it('con teclado: flechas, Enter elige y Escape cierra sin elegir', async () => {
    const onCambio = vi.fn()
    renderizar(<Combo onCambio={onCambio} />)
    await userEvent.click(campo())
    await userEvent.keyboard('{ArrowDown}{ArrowDown}')
    // Todos → Wukong → Ahri.
    expect(campo()).toHaveAttribute('aria-activedescendant', screen.getByRole('option', { name: 'Ahri' }).id)
    await userEvent.keyboard('{Enter}')
    expect(onCambio).toHaveBeenLastCalledWith(103)
    expect(campo()).toHaveValue('Ahri')
    expect(screen.queryByRole('listbox')).toBeNull()

    await userEvent.keyboard('{ArrowDown}')
    expect(screen.getByRole('option', { name: 'Ahri' })).toHaveAttribute('aria-selected', 'true')
    await userEvent.keyboard('{ArrowUp}{Escape}')
    expect(screen.queryByRole('listbox')).toBeNull()
    expect(onCambio).toHaveBeenCalledTimes(1)
    expect(campo()).toHaveValue('Ahri')
  })

  it('"Todos" limpia el filtro', async () => {
    const onCambio = vi.fn()
    renderizar(<Combo inicial={103} onCambio={onCambio} />)
    expect(campo()).toHaveValue('Ahri')
    await userEvent.click(campo())
    await userEvent.click(screen.getByRole('option', { name: 'Todos' }))
    expect(onCambio).toHaveBeenLastCalledWith(undefined)
    expect(campo()).toHaveValue('')
  })

  it('el texto buscado se muestra como texto (sin crear nodos) y se recorta', async () => {
    renderizar(<Combo />)
    await userEvent.type(campo(), '<img src=x onerror=alert(1)>')
    expect(document.querySelector('img')).toBeNull()
    expect((campo() as HTMLInputElement).value.length).toBeLessThanOrEqual(40)
    expect(campo()).toHaveAttribute('maxlength', '40')
  })

  it('los textos cambian a inglés', async () => {
    renderizar(
      <>
        <SelectorIdioma />
        <Combo />
      </>,
    )
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    await userEvent.click(screen.getByRole('combobox', { name: 'Champion' }))
    expect(screen.getByRole('group', { name: 'Most played' })).toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'All' })).toBeInTheDocument()
  })
})
