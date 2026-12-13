import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { equiposDe } from '../detalle'
import { detalle } from '../test-datos'
import { renderizar } from '../test-utils'
import { SelectorPersonaje } from './SelectorPersonaje'

const partida = detalle()

function mostrar(onElegir = vi.fn()) {
  renderizar(
    <SelectorPersonaje equipos={equiposDe(partida)} participantes={partida.participantes} elegido={partida.participantes[6]} onElegir={onElegir} />,
  )
  return onElegir
}

describe('lista de personajes', () => {
  it('tiene un grupo por equipo y marca solo al elegido', () => {
    mostrar()
    expect(within(screen.getByRole('group', { name: 'Equipo azul' })).getAllByRole('button')).toHaveLength(5)
    const rojo = screen.getByRole('group', { name: 'Equipo rojo' })
    expect(within(rojo).getAllByRole('button')).toHaveLength(5)
    expect(screen.getAllByRole('button', { pressed: true })).toEqual([within(rojo).getByRole('button', { name: /Jugador 7#LAS/ })])
  })

  it('se elige con click y con teclado', async () => {
    const onElegir = mostrar()
    await userEvent.click(screen.getByRole('button', { name: /Jugador 3#LAS/ }))
    expect(onElegir).toHaveBeenLastCalledWith(partida.participantes[2])
    await userEvent.tab()
    expect(screen.getByRole('button', { name: /Jugador 4#LAS/ })).toHaveFocus()
    await userEvent.keyboard('{Enter}')
    expect(onElegir).toHaveBeenLastCalledWith(partida.participantes[3])
  })
})
