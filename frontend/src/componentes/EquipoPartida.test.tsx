import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Recursos } from '../api/dataDragon'
import type { Equipo, Participante } from '../api/partidas'
import { participante } from '../test-datos'
import { renderizar } from '../test-utils'
import { EquipoPartida } from './EquipoPartida'
import { ProveedorRecursos } from './Recursos'

const recursos: Recursos = {
  items: new Map([[3089, { nombre: 'Sombrero', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/item/3089.png' }]]),
  hechizos: new Map([[4, { nombre: 'Destello', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/spell/SummonerFlash.png' }]]),
  runas: new Map([[8112, { nombre: 'Electrocutar', imagen: 'https://ddragon.leagueoflegends.com/cdn/img/perk-images/E.png' }]]),
}

const azul: Equipo = { equipo: 100, gano: true, asesinatos: 31, torres: 9, inhibidores: 2, dragones: 3, heraldos: 1, barones: 1 }

function equipo(participantes: Participante[], { maximo = 40_000, e = azul, onElegir = () => {} } = {}) {
  return renderizar(
    <ProveedorRecursos cargar={async () => recursos}>
      <EquipoPartida equipo={e} participantes={participantes} maximoDano={maximo} elegido={participantes[0]} onElegir={onElegir} />
    </ProveedorRecursos>,
  )
}

const completo = (n: number, cambios: Partial<Participante> = {}) =>
  participante(n, {
    items: [3089, null, null, null, null, null, 3340],
    hechizo1: 4,
    hechizo2: 14,
    runaPrincipal: 8112,
    estiloSecundario: 8300,
    nivelCampeon: 15,
    ...cambios,
  })

describe('equipo del detalle v2 (KAN-49)', () => {
  it('muestra resultado, kills totales y los objetivos del equipo', () => {
    equipo([completo(1)])
    const region = screen.getByRole('region', { name: 'Equipo azul Victoria' })
    const objetivos = within(within(region).getByRole('banner')).getAllByRole('term').map((dt) => `${dt.textContent} ${dt.nextElementSibling?.textContent}`)
    expect(objetivos).toEqual(['Kills 31', 'Torres 9', 'Inhibidores 2', 'Dragones 3', 'Heraldos 1', 'Barones 1'])
  })

  it('cada participante trae ítems, runas, hechizos, nivel, KDA, CS, daño, visión, Nota y Puesto', async () => {
    equipo([completo(1, { danoCampeones: 24_510, puntajeVision: 31, cs: 199 })])
    const fila = screen.getAllByRole('listitem')[0]
    expect(await within(fila).findByRole('img', { name: 'Sombrero' })).toBeInTheDocument()
    expect(within(fila).getByRole('img', { name: 'Destello' })).toBeInTheDocument()
    expect(within(fila).getByRole('img', { name: 'Electrocutar' })).toBeInTheDocument()
    expect(within(fila).getByRole('img', { name: 'Hechizo 14' })).toBeInTheDocument()
    expect(within(fila).getByRole('img', { name: 'Runa 8300' })).toBeInTheDocument()
    expect(fila).toHaveTextContent('Nivel 15')
    expect(fila).toHaveTextContent('KDA9/1/7')
    expect(fila).toHaveTextContent('CS199')
    expect(fila).toHaveTextContent('Daño24.510')
    expect(fila).toHaveTextContent('Visión31')
    expect(within(fila).getByText('8,9').closest('.calificacion__nota')).toHaveClass('calificacion__nota--excelente')
    expect(within(fila).getByText('Puesto 1')).toBeInTheDocument()
  })

  it('la barra de daño es proporcional y acotada, decorativa junto al número', () => {
    equipo([
      completo(1, { danoCampeones: 20_000 }),
      completo(2, { danoCampeones: 0 }),
      completo(3, { danoCampeones: 90_000 }),
      completo(4, { danoCampeones: Number.NaN }),
    ])
    const anchos = [...document.querySelectorAll<HTMLElement>('.barra-dano__relleno')].map((b) => b.style.width)
    expect(anchos).toEqual(['50%', '0%', '100%', '0%'])
    for (const barra of document.querySelectorAll('.barra-dano')) expect(barra).toHaveAttribute('aria-hidden', 'true')
  })

  it('los duos llevan marca D con texto, no solo color, y elegir un nombre avisa al detalle', async () => {
    const onElegir = vi.fn()
    const jugadores = [completo(1, { duo: true }), completo(2, { duo: true }), completo(3)]
    equipo(jugadores, { onElegir })
    const filas = screen.getAllByRole('listitem')
    expect(within(filas[0]).getByText('duo probable')).toHaveClass('solo-lector')
    expect(filas[0]).toHaveClass('participante--duo')
    expect(within(filas[2]).queryByText('duo probable')).not.toBeInTheDocument()
    expect(within(filas[0]).getByRole('button', { name: 'Jugador Uno#LAS' })).toHaveAttribute('aria-pressed', 'true')

    await userEvent.click(within(filas[2]).getByRole('button', { name: 'Jugador 3#LAS' }))
    expect(onElegir).toHaveBeenCalledWith(jugadores[2])
  })

  it('una Partida vieja: objetivos con guion y slots vacíos, sin nivel ni marcadores', () => {
    equipo([participante(1)], {
      e: { equipo: 200, gano: false, asesinatos: 7, torres: null, inhibidores: null, dragones: null, heraldos: null, barones: null },
    })
    const region = screen.getByRole('region', { name: 'Equipo rojo Derrota' })
    expect(within(region).getAllByText('–')).toHaveLength(5)
    expect(region.querySelectorAll('.participante__items .icono--vacio')).toHaveLength(7)
    expect(region.querySelectorAll('.icono--marcador')).toHaveLength(0)
    expect(region).not.toHaveTextContent('Nivel')
  })
})
