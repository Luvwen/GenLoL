import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { Catalogo, Recursos } from '../api/dataDragon'
import { partida } from '../test-datos'
import { renderizar } from '../test-utils'
import { ProveedorCampeones } from './Campeon'
import { FilaPartida } from './FilaPartida'
import { ProveedorRecursos } from './Recursos'

const catalogo: Catalogo = new Map([
  [103, { nombre: 'Ahri', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/Ahri.png' }],
  [64, { nombre: 'Lee Sin', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/LeeSin.png' }],
])

const recursos: Recursos = {
  items: new Map([[3089, { nombre: 'Sombrero', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/item/3089.png' }]]),
  hechizos: new Map([[4, { nombre: 'Destello', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/spell/SummonerFlash.png' }]]),
  runas: new Map([[8112, { nombre: 'Electrocutar', imagen: 'https://ddragon.leagueoflegends.com/cdn/img/perk-images/E.png' }]]),
}

const participantes = Array.from({ length: 10 }, (_, i) => ({
  campeonId: i === 0 ? 103 : i === 1 ? 64 : 200 + i,
  equipo: i < 5 ? 100 : 200,
  nombre: i === 0 ? 'Jugador Uno' : `J${i}`,
  etiqueta: 'LAS',
  duo: i < 2,
}))

const completa = partida({
  items: [3089, null, 9999, null, null, null, 3340],
  hechizo1: 4,
  hechizo2: 7777,
  runaPrincipal: 8112,
  estiloSecundario: 8300,
  nivelCampeon: 16,
  csPorMinuto: 7.4,
  kp: 63.2,
  dano: 24510,
  participantes,
})

function fila(p = completa) {
  return renderizar(
    <ProveedorCampeones cargar={async () => catalogo}>
      <ProveedorRecursos cargar={async () => recursos}>
        <ol>
          <FilaPartida partida={p} jugador={{ nombre: 'Jugador Uno', etiqueta: 'LAS' }} region="la2" />
        </ol>
      </ProveedorRecursos>
    </ProveedorCampeones>,
  )
}

describe('fila del historial v2 (KAN-48)', () => {
  it('muestra los bloques: juego, campeón con nivel, hechizos, runas, ítems y métricas', async () => {
    fila()
    const enlace = screen.getAllByRole('link')[0]
    expect(await within(enlace).findByRole('img', { name: 'Ahri' })).toBeInTheDocument()
    expect(within(enlace).getByText('Nivel')).toBeInTheDocument()
    expect(enlace).toHaveTextContent('16')
    expect(within(enlace).getByRole('img', { name: 'Destello' })).toBeInTheDocument()
    expect(within(enlace).getByRole('img', { name: 'Electrocutar' })).toBeInTheDocument()
    expect(within(enlace).getByRole('img', { name: 'Sombrero' })).toBeInTheDocument()
    expect(within(enlace).getByText('7,4')).toBeInTheDocument()
    expect(within(enlace).getByText('63 %')).toBeInTheDocument()
    expect(within(enlace).getByText('24.510')).toBeInTheDocument()
    // (8 + 11) / 2
    expect(within(enlace).getByText('9,50')).toBeInTheDocument()
    expect(within(enlace).getByText('Clasificatoria Solo/Dúo')).toBeInTheDocument()
  })

  it('la Nota lleva el color de su tramo y el Puesto se ve al lado', () => {
    fila(partida({ nota: 8.7, puesto: 1 }))
    expect(screen.getByText('8,7').closest('.calificacion__nota')).toHaveClass('calificacion__nota--excelente')
    expect(screen.getByText('Puesto 1')).toBeInTheDocument()
  })

  it('ids desconocidos de Data Dragon dan marcadores con texto, del mismo tamaño', async () => {
    fila()
    await screen.findByRole('img', { name: 'Sombrero' })
    expect(screen.getByRole('img', { name: 'Objeto 9999' })).toHaveClass('icono--22')
    expect(screen.getByRole('img', { name: 'Hechizo 7777' })).toBeInTheDocument()
    expect(screen.getByRole('img', { name: 'Runa 8300' })).toBeInTheDocument()
    // Slots vacíos: siguen ocupando lugar, sin texto.
    expect(document.querySelectorAll('.fila-partida__items .icono')).toHaveLength(7)
    expect(document.querySelectorAll('.fila-partida__items .icono--vacio')).toHaveLength(4)
  })

  it('los 10 jugadores en miniatura; los duos con anillo, marca D y texto, no solo color', async () => {
    fila()
    const equipos = screen.getByRole('group', { name: 'Jugadores de la Partida' })
    expect(within(equipos).getByRole('list', { name: 'Equipo azul' }).children).toHaveLength(5)
    expect(within(equipos).getByRole('list', { name: 'Equipo rojo' }).children).toHaveLength(5)
    expect(await within(equipos).findByRole('img', { name: 'Ahri, Jugador Uno#LAS (duo probable)' })).toBeInTheDocument()
    expect(within(equipos).getByRole('img', { name: 'Lee Sin, J1#LAS (duo probable)' })).toBeInTheDocument()
    expect(within(equipos).getByRole('img', { name: 'Campeón 207, J7#LAS' })).toBeInTheDocument()
    expect(equipos.querySelectorAll('.mini--duo')).toHaveLength(2)
    expect(equipos.querySelectorAll('.mini__duo')).toHaveLength(2)
    expect(equipos.querySelector('.mini--jugador')).toHaveTextContent('Jugador Uno')
    // Los equipos van fuera del enlace de la fila.
    expect(screen.getAllByRole('link')[0]).not.toContainElement(equipos)
  })

  it('una Partida vieja, sin los campos nuevos, se ve con espacios vacíos y sin romper', () => {
    fila(partida())
    expect(document.querySelectorAll('.fila-partida__items .icono--vacio')).toHaveLength(7)
    expect(document.querySelectorAll('.fila-partida__pila .icono--vacio')).toHaveLength(4)
    expect(screen.queryByText('Nivel')).not.toBeInTheDocument()
    expect(screen.getAllByText('–')).toHaveLength(3)
    expect(document.querySelector('.equipos-mini--vacio')).toHaveAttribute('aria-hidden', 'true')
    expect(screen.getByText('7,9')).toBeInTheDocument()
  })
})

describe('filtro de campeón con catálogo (KAN-48)', () => {
  it('un campeón de la URL que no está en el catálogo conserva su opción elegida', async () => {
    const { FiltrosHistorial } = await import('./FiltrosHistorial')
    renderizar(
      <ProveedorCampeones cargar={async () => catalogo}>
        <FiltrosHistorial filtros={{ campeon: 99999 }} onCambio={() => {}} campeonesVistos={[]} />
      </ProveedorCampeones>,
    )
    expect(await screen.findByRole('option', { name: 'Ahri' })).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Campeón' })).toHaveValue('99999')
    expect(screen.getByRole('option', { name: 'Campeón 99999' })).toBeInTheDocument()
  })
})
