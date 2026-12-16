import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Recursos } from '../api/dataDragon'
import type { Equipo, Participante } from '../api/partidas'
import type { RangoParticipante } from '../api/partidas'
import { detalle, participante } from '../test-datos'
import { renderizar } from '../test-utils'
import { ContenidoPartida } from './ContenidoPartida'
import { EquipoPartida } from './EquipoPartida'
import type { EstadoRangos } from './Rangos'
import { ProveedorRecursos } from './Recursos'

const recursos: Recursos = {
  items: new Map([[3089, { nombre: 'Sombrero', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/item/3089.png' }]]),
  hechizos: new Map([[4, { nombre: 'Destello', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/spell/SummonerFlash.png' }]]),
  runas: new Map([[8112, { nombre: 'Electrocutar', imagen: 'https://ddragon.leagueoflegends.com/cdn/img/perk-images/E.png' }]]),
  arboles: new Map(),
}

const azul: Equipo = { equipo: 100, gano: true, asesinatos: 31, torres: 9, inhibidores: 2, dragones: 3, heraldos: 1, barones: 1 }

type Opciones = {
  maximo?: number
  e?: Equipo
  onElegir?: (p: Participante) => void
  rangos?: EstadoRangos
  region?: 'la2' | null
  maximoRecibido?: number
  duracionSegundos?: number
}

function equipo(participantes: Participante[], { maximo = 40_000, e = azul, onElegir = () => {}, rangos, region, maximoRecibido, duracionSegundos }: Opciones = {}) {
  return renderizar(
    <ProveedorRecursos cargar={async () => recursos}>
      <EquipoPartida
        equipo={e}
        participantes={participantes}
        maximoDano={maximo}
        maximoRecibido={maximoRecibido}
        duracionSegundos={duracionSegundos}
        region={region}
        rangos={rangos}
        elegido={participantes[0]}
        onElegir={onElegir}
      />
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

const rango = (cambios: Partial<RangoParticipante> = {}): RangoParticipante => ({
  posicion: 0,
  nombre: 'Jugador Uno',
  etiqueta: 'LAS',
  tier: 'GOLD',
  division: 'II',
  lp: 45,
  nivelInvocador: 212,
  ...cambios,
})
const listo = (...rangos: RangoParticipante[]): EstadoRangos => ({ tipo: 'listo', rangos: new Map(rangos.map((r) => [r.posicion, r])) })

describe('equipo del detalle (KAN-49, KAN-80)', () => {
  it('muestra resultado, kills totales y los objetivos del equipo', () => {
    equipo([completo(1)])
    const region = screen.getByRole('region', { name: 'Equipo azul Victoria' })
    const objetivos = within(within(region).getByRole('banner')).getAllByRole('term').map((dt) => `${dt.textContent} ${dt.nextElementSibling?.textContent}`)
    expect(objetivos).toEqual(['Kills 31', 'Torres 9', 'Inhibidores 2', 'Dragones 3', 'Heraldos 1', 'Barones 1'])
  })

  it('cada fila trae campeón con nivel, Riot ID, nota y puesto, KDA y ratio, CS, ítems y centinelas', async () => {
    equipo([completo(1, { cs: 183, centinelasControl: 4, centinelasColocadas: 12, centinelasDestruidas: 3 })], { duracionSegundos: 1830 })
    const fila = screen.getAllByRole('listitem')[0]
    expect(await within(fila).findByRole('img', { name: 'Sombrero' })).toBeInTheDocument()
    expect(within(fila).getByRole('img', { name: 'Destello' })).toBeInTheDocument()
    expect(within(fila).getByRole('img', { name: 'Electrocutar' })).toBeInTheDocument()
    expect(within(fila).getByRole('img', { name: 'Hechizo 14' })).toBeInTheDocument()
    expect(within(fila).getByRole('img', { name: 'Runa 8300' })).toBeInTheDocument()
    expect(fila.querySelectorAll('.participante__items .icono')).toHaveLength(7)
    expect(fila.querySelectorAll('.participante__items .icono--vacio')).toHaveLength(5)
    expect(fila.querySelector('.participante__nivel')).toHaveTextContent('Nivel 15')
    expect(within(fila).getByRole('button', { name: 'Jugador Uno#LAS' })).toHaveAttribute('title', 'Jugador Uno#LAS')
    expect(within(fila).getByText('8,9').closest('.calificacion__nota')).toHaveClass('nivel-7')
    expect(within(fila).getByText('Puesto 1')).toBeInTheDocument()
    // 9 / 1 / 7 -> (9 + 7) / 1 = 16,00
    expect(fila.querySelector('.participante__kda-valor')).toHaveTextContent('9 / 1 / 7')
    expect(fila.querySelector('.participante__ratio')).toHaveTextContent('16,00')
    // 183 CS en 30,5 min = 6,0
    expect(fila.querySelector('.participante__cs')).toHaveTextContent('183')
    expect(fila.querySelector('.participante__cs-min')).toHaveTextContent('6,0 CS/min')
    expect(within(fila).getByRole('group', { name: /Centinelas.*4 \/ 12 \/ 3/ })).toBeInTheDocument()
  })

  it('Nota con decimales y Puesto de dos cifras se escriben completos (KAN-98)', () => {
    equipo([completo(1, { nota: 4.5, puesto: 10 })])
    const nota = document.querySelector('.participante__nota')!
    expect(nota.querySelector('.calificacion__nota')).toHaveTextContent(/^Nota 4,5$/)
    expect(nota.querySelector('.calificacion__puesto')).toHaveTextContent(/^Puesto 10$/)
  })

  it('Abandono, Calculando y Sin Nota muestran su etiqueta y el Puesto cuando lo hay (KAN-98)', () => {
    equipo([
      completo(1, { estado: 'ABANDONO', nota: null, puesto: 10 }),
      completo(2, { estado: 'PENDIENTE', nota: null, puesto: null }),
      completo(3, { estado: 'COLA_NO_EVALUABLE', nota: null, puesto: null }),
    ])
    const celdas = [...document.querySelectorAll('.participante__nota')]
    expect(celdas[0]).toHaveTextContent(/Abandono.*Puesto 10/)
    expect(celdas[1]).toHaveTextContent('Calculando')
    expect(celdas[2]).toHaveTextContent('Sin Nota')
  })

  it('sin muertes el ratio es Perfecto; sin datos de centinelas, guion', () => {
    equipo([completo(5, { asesinatos: 3, muertes: 0, asistencias: 2 })])
    const fila = screen.getAllByRole('listitem')[0]
    expect(fila.querySelector('.participante__ratio')).toHaveTextContent('Perfecto')
    expect(within(fila).getByRole('group', { name: /Centinelas.*: —$/ })).toBeInTheDocument()
  })

  it('el rango sale de la carga: "Oro II · 45 LP"; Master o más sin división', () => {
    equipo([completo(1, { posicion: 0 }), completo(2, { posicion: 1 })], {
      rangos: listo(rango(), rango({ posicion: 1, tier: 'MASTER', division: 'I', lp: 210 })),
    })
    const filas = screen.getAllByRole('listitem')
    expect(filas[0].querySelector('.participante__rango')).toHaveTextContent(/^Oro II · 45 LP$/)
    expect(filas[1].querySelector('.participante__rango')).toHaveTextContent(/^Maestro · 210 LP$/)
  })

  it('sin rango muestra "Nivel N" de invocador, y sin ningún dato un guion', () => {
    equipo([completo(1, { posicion: 0 }), completo(2, { posicion: 1, nivelInvocador: 87 }), completo(3, { posicion: 2 })], {
      rangos: listo(rango({ tier: null, division: null, lp: null, nivelInvocador: 301 }), rango({ posicion: 1, tier: null, division: null, lp: null, nivelInvocador: null })),
    })
    const textos = screen.getAllByRole('listitem').map((f) => f.querySelector('.participante__rango')?.textContent)
    expect(textos).toEqual(['Nivel 301', 'Nivel 87', '—'])
  })

  it('si la carga de rangos falla, la fila sigue entera con guion', () => {
    equipo([completo(1)], { rangos: { tipo: 'error' } })
    const fila = screen.getAllByRole('listitem')[0]
    expect(fila.querySelector('.participante__rango')).toHaveTextContent('—')
    expect(within(fila).getByRole('button', { name: 'Jugador Uno#LAS' })).toBeInTheDocument()
    expect(fila).toHaveTextContent('9 / 1 / 7')
  })

  it('con la carga fallida no se usa el nivel del participante: guion y no "Nivel 87"', () => {
    equipo([completo(1, { nivelInvocador: 87 })], { rangos: { tipo: 'error' } })
    const r = screen.getAllByRole('listitem')[0].querySelector('.participante__rango')
    expect(r).toHaveTextContent(/^—$/)
    expect(r).not.toHaveTextContent('Nivel 87')
  })

  it('mientras carga, marcador con texto accesible', () => {
    equipo([completo(1)], { rangos: { tipo: 'cargando' } })
    const rangoFila = screen.getAllByRole('listitem')[0].querySelector('.participante__rango')
    expect(rangoFila).toHaveAttribute('aria-busy', 'true')
    expect(rangoFila).toHaveTextContent('Cargando rango')
  })

  it('las barras de daño hecho y recibido son medidores proporcionales al máximo de cada métrica', () => {
    equipo(
      [
        completo(1, { danoCampeones: 20_000, danoRecibido: 15_000 }),
        completo(2, { danoCampeones: 0, danoRecibido: 30_000 }),
        completo(3, { danoCampeones: 90_000, danoRecibido: null }),
        completo(4, { danoCampeones: Number.NaN, danoRecibido: 0 }),
      ],
      { maximoRecibido: 30_000 },
    )
    const ancho = (nombre: RegExp) => screen.getAllByRole('meter', { name: nombre }).map((m) => (m.firstElementChild as HTMLElement).style.width)
    expect(ancho(/Daño hecho/)).toEqual(['50%', '0%', '100%'])
    expect(ancho(/Daño recibido/)).toEqual(['50%', '100%', '0%'])
    const primero = screen.getByRole('meter', { name: 'Daño hecho: 20.000' })
    expect(primero).toHaveAttribute('aria-valuenow', '20000')
    expect(primero).toHaveAttribute('aria-valuemin', '0')
    expect(primero).toHaveAttribute('aria-valuemax', '40000')
    // Sin daño recibido: barra vacía y guion, sin medidor.
    expect(screen.getByRole('img', { name: 'Daño recibido: —' })).toBeInTheDocument()
  })

  it('el enlace al Perfil codifica el Riot ID y el nombre se muestra como texto', () => {
    equipo([completo(1, { nombre: 'Año Raro', etiqueta: 'ñu1' }), completo(2, { nombre: '<b>x</b>', etiqueta: 'LAS' })], { region: 'la2' })
    const enlace = screen.getByRole('link', { name: 'Ver perfil de Año Raro#ñu1' })
    expect(enlace).toHaveAttribute('href', '/perfil/la2/A%C3%B1o%20Raro-%C3%B1u1')
    expect(screen.getByRole('button', { name: '<b>x</b>#LAS' })).toHaveTextContent('<b>x</b>#LAS')
    expect(document.querySelector('.participante b')).toBeNull()
  })

  it('sin región válida no hay enlace al Perfil', () => {
    equipo([completo(1)], { region: null })
    expect(screen.queryByRole('link')).not.toBeInTheDocument()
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
    expect(region.querySelector('.participante__nivel')).toBeNull()
  })
})

describe('contenido de la Partida: Equipos (KAN-80)', () => {
  // El equipo 200 gana: va arriba aunque su id sea mayor.
  const partidaGana200 = () =>
    detalle({
      participantes: Array.from({ length: 10 }, (_, i) => participante(i + 1, { gano: i >= 5, posicion: i, oro: 10_000, asesinatos: i >= 5 ? 6 : 2 })),
    })

  function contenido(cargarRangos = async () => [rango()]) {
    return renderizar(
      <ProveedorRecursos cargar={async () => recursos}>
        <ContenidoPartida partida={partidaGana200()} vista="equipos" elegido={undefined} onCambio={() => {}} cargarRangos={cargarRangos} />
      </ProveedorRecursos>,
    )
  }

  it('el ganador va arriba y el perdedor abajo, con la barra de totales entre ambos', () => {
    contenido()
    const orden = [...document.querySelectorAll('.equipos-partida > *')].map((e) => e.className.split(' ')[0])
    expect(orden).toEqual(['equipo-partida', 'totales-equipos', 'equipo-partida'])
    const regiones = screen.getAllByRole('region').map((r) => r.getAttribute('aria-labelledby'))
    expect(regiones).toHaveLength(2)
    expect(document.querySelectorAll('.equipo-partida')[0]).toHaveClass('equipo-partida--rojo', 'equipo-partida--victoria')
    expect(document.querySelectorAll('.equipo-partida')[1]).toHaveClass('equipo-partida--azul', 'equipo-partida--derrota')
  })

  it('la barra central muestra kills y oro totales de cada equipo, con nombre accesible completo', () => {
    contenido()
    const totales = screen.getByRole('group', { name: 'Totales por equipo' })
    // Rojo (200) gana: 5 x 6 kills y 50k de oro; azul, 5 x 2 y 50k.
    const kills = within(totales).getByRole('group', { name: 'Kills: azul 10, rojo 30' })
    expect(kills).toHaveTextContent('30')
    expect(kills.querySelector<HTMLElement>('.totales-equipos__relleno')?.style.width).toBe('75%')
    const oro = within(totales).getByRole('group', { name: 'Oro: azul 50,0k, rojo 50,0k' })
    expect(oro.querySelector<HTMLElement>('.totales-equipos__relleno')?.style.width).toBe('50%')
  })

  it('los rangos se piden una vez al abrir la pestaña y llegan a las filas', async () => {
    const cargar = vi.fn(async () => [rango()])
    contenido(cargar)
    expect(await screen.findByText('Oro II · 45 LP')).toBeInTheDocument()
    expect(cargar).toHaveBeenCalledTimes(1)
    expect(cargar).toHaveBeenCalledWith('LA2_1', expect.any(AbortSignal))
  })

  it('un fallo de la carga deja guiones sin romper las filas', async () => {
    contenido(async () => {
      throw new Error('429')
    })
    await waitFor(() => expect(document.querySelectorAll('.participante__rango--cargando')).toHaveLength(0))
    expect(screen.getAllByRole('listitem')).toHaveLength(10)
    expect(document.querySelector('.participante__rango')).toHaveTextContent('—')
  })
})
