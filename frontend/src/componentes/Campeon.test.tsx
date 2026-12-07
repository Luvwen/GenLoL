import { fireEvent, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
// El static site se configura en render.yaml (raíz del repo): se lee tal cual para revisar sus cabeceras.
import yaml from '../../../render.yaml?raw'
import type { Catalogo } from '../api/dataDragon'
import { SelectorIdioma } from './SelectorIdioma'
import { partida } from '../test-datos'
import { renderizar } from '../test-utils'
import { Campeon, ProveedorCampeones } from './Campeon'
import { FilaPartida } from './FilaPartida'

const IMAGEN = 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/MonkeyKing.png'
const catalogo = (nombre = 'Wukong'): Catalogo => new Map([[62, { nombre, imagen: IMAGEN }]])

describe('campeón', () => {
  it('muestra nombre e imagen decorativa sin Referer', async () => {
    renderizar(
      <ProveedorCampeones cargar={async () => catalogo()}>
        <Campeon id={62} />
      </ProveedorCampeones>,
    )

    expect(await screen.findByText('Wukong')).toBeInTheDocument()
    const imagen = document.querySelector('img')!
    expect(imagen).toHaveAttribute('src', IMAGEN)
    expect(imagen).toHaveAttribute('alt', '')
    expect(imagen).toHaveAttribute('referrerpolicy', 'no-referrer')
  })

  it('sin catálogo (Data Dragon caído) queda "Campeón {id}"', async () => {
    const cargar = vi.fn(async () => Promise.reject(new Error('caído')))
    renderizar(
      <ProveedorCampeones cargar={cargar}>
        <Campeon id={62} />
      </ProveedorCampeones>,
    )

    await vi.waitFor(() => expect(cargar).toHaveBeenCalled())
    expect(screen.getByText('Campeón 62')).toBeInTheDocument()
    expect(document.querySelector('img')).toBeNull()
  })

  it('un id que no está en el catálogo queda con el texto de respaldo', async () => {
    renderizar(
      <ProveedorCampeones cargar={async () => catalogo()}>
        <Campeon id={62} />
        <Campeon id={999} />
      </ProveedorCampeones>,
    )

    expect(await screen.findByText('Wukong')).toBeInTheDocument()
    expect(screen.getByText('Campeón 999')).toBeInTheDocument()
  })

  it('si la imagen no carga, queda un marcador y el nombre', async () => {
    renderizar(
      <ProveedorCampeones cargar={async () => catalogo()}>
        <Campeon id={62} />
      </ProveedorCampeones>,
    )

    await screen.findByText('Wukong')
    fireEvent.error(document.querySelector('img')!)
    expect(document.querySelector('img')).toBeNull()
    expect(screen.getByTestId('campeon-marcador')).toBeInTheDocument()
    expect(screen.getByText('Wukong')).toBeInTheDocument()
  })

  it('el nombre se muestra como texto, nunca como HTML', async () => {
    renderizar(
      <ProveedorCampeones cargar={async () => catalogo('<img src=x onerror=alert(1)>')}>
        <Campeon id={62} />
      </ProveedorCampeones>,
    )

    expect(await screen.findByText('<img src=x onerror=alert(1)>')).toBeInTheDocument()
    expect(document.querySelectorAll('img')).toHaveLength(1)
  })

  it('pide el catálogo del idioma activo al cambiarlo', async () => {
    const cargar = vi.fn(async (idioma: string) => catalogo(idioma === 'en' ? 'Wukong EN' : 'Wukong'))
    renderizar(
      <ProveedorCampeones cargar={cargar}>
        <SelectorIdioma />
        <Campeon id={62} />
      </ProveedorCampeones>,
    )

    await screen.findByText('Wukong')
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(await screen.findByText('Wukong EN')).toBeInTheDocument()
    expect(cargar).toHaveBeenLastCalledWith('en')
  })

  it('si el catálogo del idioma nuevo falla, vuelve al texto de respaldo (no deja el idioma anterior)', async () => {
    const cargar = vi.fn(async (idioma: string) => (idioma === 'en' ? Promise.reject(new Error('caído')) : catalogo()))
    renderizar(
      <ProveedorCampeones cargar={cargar}>
        <SelectorIdioma />
        <Campeon id={62} />
      </ProveedorCampeones>,
    )

    await screen.findByText('Wukong')
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(await screen.findByText('Champion 62')).toBeInTheDocument()
  })

  it('la fila del historial muestra el nombre del campeón', async () => {
    renderizar(
      <ProveedorCampeones cargar={async () => catalogo()}>
        <ol>
          <FilaPartida partida={partida({ campeonId: 62 })} />
        </ol>
      </ProveedorCampeones>,
    )

    expect(await screen.findByRole('img', { name: 'Wukong' })).toBeInTheDocument()
  })
})

describe('cabeceras del static site (render.yaml)', () => {
  const csp = /name: Content-Security-Policy\s+value: "([^"]+)"/.exec(yaml)?.[1] ?? ''
  const directiva = (nombre: string) =>
    csp
      .split(';')
      .map((d) => d.trim().split(/\s+/))
      .find(([n]) => n === nombre)
      ?.slice(1) ?? []

  it('abre Data Dragon solo en connect-src e img-src, con el host exacto', () => {
    expect(directiva('connect-src')).toContain('https://ddragon.leagueoflegends.com')
    expect(directiva('img-src')).toContain('https://ddragon.leagueoflegends.com')
    expect(directiva('default-src')).toEqual(["'self'"])
    expect(directiva('style-src')).toEqual(["'self'"])
    expect(directiva('script-src')).toEqual([])
    expect(csp).not.toMatch(/\*|https:(\s|;|$)/)
  })

  it('no manda Referer a terceros', () => {
    expect(yaml).toMatch(/name: Referrer-Policy\s+value: no-referrer\b/)
  })
})
