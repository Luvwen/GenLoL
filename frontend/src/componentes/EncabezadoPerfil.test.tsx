import { act, fireEvent, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Perfil } from '../api/perfiles'
import { perfil } from '../test-datos'
import { renderizar } from '../test-utils'
import { EncabezadoPerfil, IconoPerfil } from './EncabezadoPerfil'
import { SelectorIdioma } from './SelectorIdioma'

const AHORA = Date.parse('2026-12-07T10:00:00Z')
const SOLO = { id: 420, nombre: 'Ranked Solo/Duo', evaluable: true }
const FLEX = { id: 440, nombre: 'Ranked Flex', evaluable: true }

function encabezado(cambios: Partial<Perfil> = {}, cargar = vi.fn(async () => '26.23.1')) {
  const vista = renderizar(
    <>
      <SelectorIdioma />
      <EncabezadoPerfil
        perfil={perfil(cambios)}
        region="la2"
        riotId={{ nombre: 'Jugador Uno', etiqueta: 'LAS' }}
        onActualizado={() => {}}
        cargarVersionIcono={cargar}
        ahora={() => AHORA}
      />
    </>,
  )
  return { ...vista, cargar }
}

const insignias = () => Array.from(document.querySelectorAll('.encabezado-perfil__rangos .insignia-rango')).map((e) => e.textContent)

describe('encabezado del Perfil', () => {
  it('muestra el rango actual por cola y el final de cada temporada, con brillo desde Maestro', () => {
    encabezado({
      rangos: [
        { cola: SOLO, tier: 'MASTER', division: null, lp: 120, victorias: 50, derrotas: 40, registradoEn: '2026-12-06T00:00:00Z' },
        { cola: FLEX, tier: 'GOLD', division: 'II', lp: 30, victorias: 5, derrotas: 4, registradoEn: '2026-12-06T00:00:00Z' },
      ],
      temporadas: [{ temporada: '2026-S2', nombre: 'Split 2', cola: SOLO, tier: 'DIAMOND', division: 'I', lp: 75 }],
    })

    expect(insignias()).toEqual(['Solo/Duo Maestro 120 LP', 'Flex Oro II 30 LP', '2026-S2 Solo/Duo Diamante I'])
    expect(document.querySelector('[data-tier="maestro"]')).toHaveClass('insignia-rango--brillo')
    expect(document.querySelector('[data-tier="oro"]')).not.toHaveClass('insignia-rango--brillo')
  })

  it('sin rango ni temporadas cada cola dice "Sin rango", sin error', () => {
    encabezado({ rangos: [], temporadas: [] })
    expect(insignias()).toEqual(['Solo/Duo Sin rango', 'Flex Sin rango'])
  })

  it('una respuesta vieja, sin los campos nuevos, se ve igual de completa', () => {
    encabezado()
    expect(insignias()).toEqual(['Solo/Duo Sin rango', 'Flex Sin rango'])
    expect(screen.getByText('Todavía no hay partidas evaluables recientes.')).toBeInTheDocument()
    expect(screen.getByTestId('icono-reemplazo')).toHaveTextContent('J')
  })

  it('dice hace cuánto se actualizó y, sin fecha, que todavía no se actualizó', () => {
    const { unmount } = encabezado({ ultimaActualizacion: '2026-12-07T09:55:00Z' })
    expect(screen.getByText('Actualizado hace 5 minutos')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Actualizar' })).toBeEnabled()
    unmount()

    const otro = encabezado({ ultimaActualizacion: '2026-12-05T08:00:00Z' })
    expect(screen.getByText('Actualizado anteayer')).toBeInTheDocument()
    otro.unmount()

    encabezado({ ultimaActualizacion: null })
    expect(screen.getByText('Todavía no se actualizó')).toBeInTheDocument()
  })

  it('"actualizado hace X" se refresca cada minuto', () => {
    vi.useFakeTimers()
    try {
      let reloj = AHORA
      renderizar(
        <EncabezadoPerfil
          perfil={perfil({ ultimaActualizacion: '2026-12-07T09:55:00Z' })}
          region="la2"
          riotId={{ nombre: 'Jugador Uno', etiqueta: 'LAS' }}
          onActualizado={() => {}}
          cargarVersionIcono={async () => '26.23.1'}
          ahora={() => reloj}
        />,
      )
      expect(screen.getByText('Actualizado hace 5 minutos')).toBeInTheDocument()
      reloj += 60 * 60_000
      act(() => {
        vi.advanceTimersByTime(60_000)
      })
      expect(screen.getByText('Actualizado hace 1 hora')).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })

  it('la forma reciente usa el N real y formatea WR, Nota y Puesto', () => {
    encabezado({ forma: { partidas: 7, victorias: 4, winrate: 57.1, notaPromedio: 6.84, puestoPromedio: 4.29 } })

    expect(screen.getByRole('heading', { name: 'Últimas 7 partidas evaluables' })).toBeInTheDocument()
    const datos = document.querySelector('.forma__datos')!
    expect(datos).toHaveTextContent('% de victorias57 %')
    expect(datos).toHaveTextContent('Nota promedio6,8')
    expect(datos).toHaveTextContent('Puesto promedio4,3')
  })

  it('con 0 partidas evaluables muestra un texto y no ceros', () => {
    encabezado({ forma: { partidas: 0, victorias: 0, winrate: null, notaPromedio: null, puestoPromedio: null } })
    expect(screen.getByText('Todavía no hay partidas evaluables recientes.')).toBeInTheDocument()
    expect(document.querySelector('.forma')).toBeNull()
  })

  it('cambia todos los textos a inglés', async () => {
    encabezado({
      ultimaActualizacion: '2026-12-07T09:00:00Z',
      nivel: 312,
      forma: { partidas: 1, victorias: 1, winrate: 100, notaPromedio: 8, puestoPromedio: 1 },
    })
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))

    expect(insignias()).toEqual(['Solo/Duo Unranked', 'Flex Unranked'])
    expect(screen.getByText('Updated 1 hour ago')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Last rated game' })).toBeInTheDocument()
    expect(screen.getByText('Win rate')).toBeInTheDocument()
    expect(screen.getByText('Level')).toBeInTheDocument()
    expect(screen.getByRole('list', { name: 'Ranks' })).toBeInTheDocument()
  })

  it('un nombre con HTML se ve como texto', () => {
    encabezado({ nombre: '<img src=x onerror=alert(1)>' })
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('<img src=x onerror=alert(1)>#LAS')
    expect(document.querySelector('img[src="x"]')).toBeNull()
  })
})

describe('ícono de invocador', () => {
  it('arma la URL con la versión validada y muestra el nivel', async () => {
    renderizar(<IconoPerfil iconoId={4568} nivel={312} nombre="Jugador" cargar={async () => '26.23.1'} />)

    const imagen = await screen.findByRole('presentation')
    expect(imagen).toHaveAttribute('src', 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/profileicon/4568.png')
    expect(imagen).toHaveAttribute('referrerpolicy', 'no-referrer')
    expect(document.querySelector('.icono-perfil__nivel')).toHaveTextContent('Nivel 312')
  })

  it('si la imagen falla queda la inicial', async () => {
    renderizar(<IconoPerfil iconoId={4568} nivel={null} nombre="zeta" cargar={async () => '26.23.1'} />)

    fireEvent.error(await screen.findByRole('presentation'))
    expect(screen.getByTestId('icono-reemplazo')).toHaveTextContent('Z')
    expect(document.querySelector('.icono-perfil__nivel')).toBeNull()
  })

  it('un id no entero o fuera de rango no genera ninguna petición', async () => {
    for (const id of [Number.NaN, 1.5, -1, 100_001, '12' as unknown as number, null]) {
      const cargar = vi.fn(async () => '26.23.1')
      const { unmount } = renderizar(<IconoPerfil iconoId={id} nivel={10} nombre="Jugador" cargar={cargar} />)
      await Promise.resolve()
      expect(cargar).not.toHaveBeenCalled()
      expect(document.querySelector('img')).toBeNull()
      unmount()
    }
  })

  it('una versión de Data Dragon inválida tampoco arma URL', async () => {
    const cargar = vi.fn(async () => '../../evil')
    renderizar(<IconoPerfil iconoId={1} nivel={1} nombre="Jugador" cargar={cargar} />)
    await vi.waitFor(() => expect(cargar).toHaveBeenCalled())
    expect(document.querySelector('img')).toBeNull()
  })
})
