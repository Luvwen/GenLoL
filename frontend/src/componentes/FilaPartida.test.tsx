import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Catalogo, Recursos } from '../api/dataDragon'
import { detalle, partida } from '../test-datos'
import { renderizar } from '../test-utils'
import { ProveedorCampeones } from './Campeon'
import { FilaPartida } from './FilaPartida'
import { ProveedorRecursos } from './Recursos'

const catalogo: Catalogo = new Map([
  [103, { nombre: 'Ahri', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/Ahri.png' }],
  [136, { nombre: 'Aurelion Sol', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/AurelionSol.png' }],
  [64, { nombre: 'Lee Sin', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/LeeSin.png' }],
])

const recursos: Recursos = {
  items: new Map([[3089, { nombre: 'Sombrero', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/item/3089.png' }]]),
  hechizos: new Map([[4, { nombre: 'Destello', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/spell/SummonerFlash.png' }]]),
  runas: new Map([[8112, { nombre: 'Electrocutar', imagen: 'https://ddragon.leagueoflegends.com/cdn/img/perk-images/E.png' }]]),
  arboles: new Map(),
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
    const tarjeta = document.querySelector<HTMLElement>('.fila-partida')!
    expect(await within(tarjeta).findByRole('img', { name: 'Ahri' })).toBeInTheDocument()
    expect(within(tarjeta).getByText('Nivel')).toBeInTheDocument()
    expect(tarjeta).toHaveTextContent('16')
    expect(within(tarjeta).getByRole('img', { name: 'Destello' })).toBeInTheDocument()
    expect(within(tarjeta).getByRole('img', { name: 'Electrocutar' })).toBeInTheDocument()
    expect(within(tarjeta).getByRole('img', { name: 'Sombrero' })).toBeInTheDocument()
    expect(within(tarjeta).getByText('7,4')).toBeInTheDocument()
    expect(within(tarjeta).getByText('63 %')).toBeInTheDocument()
    expect(within(tarjeta).getByText('24.510')).toBeInTheDocument()
    // (8 + 11) / 2
    expect(within(tarjeta).getByText('9,50')).toBeInTheDocument()
    expect(within(tarjeta).getByText('Clasificatoria Solo/Dúo')).toBeInTheDocument()
  })

  it('con campeón de nombre largo y cola larga, el DOM muestra todo completo (KAN-95)', async () => {
    fila(partida({ campeonId: 136, rol: 'JUNGLE', gano: false, duracionSegundos: 1102, cola: { id: 420, nombre: 'Clasificatoria Solo/Dúo', evaluable: true } }))
    const tarjeta = document.querySelector<HTMLElement>('.fila-partida')!
    expect(within(tarjeta).getByText('Derrota')).toBeInTheDocument()
    expect(within(tarjeta).getByText('Clasificatoria Solo/Dúo')).toBeInTheDocument()
    expect(tarjeta.querySelector('.fila-partida__fecha')).toHaveTextContent('1 dic 2026')
    expect(tarjeta.querySelector('.fila-partida__duracion')).toHaveTextContent('18:22 · Jungla')
    const enlace = await screen.findByRole('link', { name: 'Tu estilo con Aurelion Sol' })
    expect(enlace).toHaveTextContent('Tu estilo con Aurelion Sol')
  })

  it('la Nota lleva el color de su nivel (8,7 → 7) y el Puesto se ve al lado', () => {
    fila(partida({ nota: 8.7, puesto: 1 }))
    expect(screen.getByText('8,7').closest('.calificacion__nota')).toHaveClass('nivel-7')
    expect(screen.getByText('Puesto 1')).toBeInTheDocument()
  })

  it('el Puesto 1 lleva glow dorado; el Puesto 2 no', () => {
    const { unmount } = fila(partida({ nota: 9.1, puesto: 1 }))
    expect(screen.getByText('Puesto 1')).toHaveClass('calificacion__puesto--primero')
    unmount()
    fila(partida({ nota: 8.2, puesto: 2 }))
    expect(screen.getByText('Puesto 2')).not.toHaveClass('calificacion__puesto--primero')
  })

  it('la Nota máxima (10,0) sigue con su clase de nivel', () => {
    fila(partida({ nota: 10, puesto: 1 }))
    expect(screen.getByText('10,0').closest('.calificacion__nota')).toHaveClass('nivel-8')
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

  it('los 10 jugadores como retratos; los duos con anillo y texto, no solo color (KAN-59)', async () => {
    fila()
    const equipos = screen.getByRole('group', { name: 'Jugadores de la Partida' })
    expect(within(equipos).getByRole('list', { name: 'Equipo azul' }).children).toHaveLength(5)
    expect(within(equipos).getByRole('list', { name: 'Equipo rojo' }).children).toHaveLength(5)
    expect(await within(equipos).findByRole('img', { name: 'Ahri, Jugador Uno#LAS (duo probable)' })).toBeInTheDocument()
    expect(within(equipos).getByRole('img', { name: 'Lee Sin, J1#LAS (duo probable)' })).toBeInTheDocument()
    expect(within(equipos).getByRole('img', { name: 'Campeón 207, J7#LAS' })).toBeInTheDocument()
    expect(equipos.querySelectorAll('.mini--duo')).toHaveLength(2)
    expect(equipos.querySelector('.mini--jugador')).toContainElement(await within(equipos).findByRole('img', { name: /Jugador Uno#LAS/ }))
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

/** API simulada: responde cada pedido con lo que diga `responder`, y guarda URL y señal. */
function api(responder: (n: number) => Response | Promise<Response> = () => new Response(JSON.stringify(detalle()))) {
  const pedidos: { url: string; signal?: AbortSignal | null }[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string, init?: RequestInit) => {
      pedidos.push({ url, signal: init?.signal })
      return responder(pedidos.length)
    }),
  )
  return pedidos
}

const flecha = () => screen.getByRole('button', { name: /^Detalle de la Partida/ })
const panel = () => document.getElementById(flecha().getAttribute('aria-controls')!)!

describe('fila desplegable (KAN-68)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('cerrada no pide nada; un click en la cabecera despliega el Resumen y otro la cierra', async () => {
    const pedidos = api()
    fila()
    expect(flecha()).toHaveAttribute('aria-expanded', 'false')
    expect(flecha()).toHaveAccessibleName(/Victoria.*Clasificatoria Solo\/Dúo/)
    expect(panel()).not.toBeVisible()
    expect(pedidos).toHaveLength(0)

    await userEvent.click(screen.getByText('8 / 2 / 11'))
    expect(flecha()).toHaveAttribute('aria-expanded', 'true')
    expect(await screen.findByRole('tab', { name: 'Resumen' })).toHaveAttribute('aria-selected', 'true')
    expect(within(panel()).getByRole('group', { name: 'Equipo azul Victoria' })).toBeVisible()
    expect(within(panel()).getByRole('link', { name: /^Ver Partida/ })).toHaveAttribute(
      'href',
      '/partida/LA2_1?jugador=Jugador%20Uno-LAS',
    )

    await userEvent.click(screen.getByText('8 / 2 / 11'))
    expect(flecha()).toHaveAttribute('aria-expanded', 'false')
    expect(panel()).not.toBeVisible()
  })

  it('"Ver Partida ↗" es la 4ª entrada de la barra: un enlace a otra pestaña, no una pestaña con panel (KAN-84)', async () => {
    api()
    fila()
    await userEvent.click(flecha())
    const enlace = await within(panel()).findByRole('link', { name: /^Ver Partida/ })
    expect(enlace).toHaveAccessibleName('Ver Partida (se abre en una pestaña nueva)')
    expect(enlace).toHaveAttribute('target', '_blank')
    expect(enlace).toHaveAttribute('rel', 'noopener noreferrer')
    expect(enlace).toHaveTextContent('↗')
    expect(enlace).not.toHaveAttribute('role')
    expect(enlace).not.toHaveAttribute('aria-controls')

    const barra = within(panel()).getByRole('tablist').parentElement!
    expect([...barra.children].at(-1)).toBe(enlace)
    expect(within(panel()).getAllByRole('tab')).toHaveLength(3)
  })

  it('activar "Ver Partida" con Enter no cambia la pestaña activa del detalle (KAN-84)', async () => {
    api()
    fila()
    await userEvent.click(flecha())
    await userEvent.click(await screen.findByRole('tab', { name: 'Build' }))
    const enlace = within(panel()).getByRole('link', { name: /^Ver Partida/ })
    enlace.focus()
    await userEvent.keyboard('{Enter}')
    expect(screen.getByRole('tab', { name: 'Build' })).toHaveAttribute('aria-selected', 'true')
    expect(enlace).toHaveFocus()
  })

  it('mientras carga o si falla, "Ver Partida ↗" sigue disponible fuera de las pestañas', async () => {
    api(() => new Response('', { status: 500 }))
    fila()
    await userEvent.click(flecha())
    await within(panel()).findByRole('button', { name: 'Reintentar' })
    const enlace = within(panel()).getByRole('link', { name: /^Ver Partida/ })
    expect(enlace).toHaveAttribute('target', '_blank')
    expect(within(panel()).queryByRole('tablist')).not.toBeInTheDocument()
  })

  it('la flecha abre y cierra con Enter y Espacio', async () => {
    api()
    fila()
    flecha().focus()
    await userEvent.keyboard('{Enter}')
    expect(flecha()).toHaveAttribute('aria-expanded', 'true')
    await userEvent.keyboard(' ')
    expect(flecha()).toHaveAttribute('aria-expanded', 'false')
  })

  it('"Tu estilo con…" y los clicks dentro del detalle no abren ni cierran', async () => {
    const pedidos = api()
    fila()
    await userEvent.click(screen.getByRole('link', { name: /Tu estilo/ }))
    expect(flecha()).toHaveAttribute('aria-expanded', 'false')
    expect(pedidos).toHaveLength(0)

    await userEvent.click(flecha())
    await userEvent.click(await screen.findByRole('tab', { name: 'Nota y rasgos' }))
    expect(flecha()).toHaveAttribute('aria-expanded', 'true')
  })

  it('Nota y rasgos empieza en el jugador del Perfil; reabrir conserva la pestaña y no repite el pedido', async () => {
    const pedidos = api()
    fila()
    await userEvent.click(flecha())
    await userEvent.click(await screen.findByRole('tab', { name: 'Nota y rasgos' }))
    expect(screen.getByRole('group', { name: 'Jugador Uno#LAS' })).toBeInTheDocument()

    await userEvent.click(flecha())
    await userEvent.click(flecha())
    expect(screen.getByRole('tab', { name: 'Nota y rasgos' })).toHaveAttribute('aria-selected', 'true')
    // Los rangos se piden al abrir Resumen (KAN-80) y no se repiten al reabrir.
    expect(pedidos.map((p) => new URL(p.url).pathname)).toEqual(['/partidas/LA2_1', '/partidas/LA2_1/rangos'])
  })

  it('muestra la carga; si falla, el error con Reintentar y sin reintento automático', async () => {
    const pedidos = api((n) => (n === 1 ? new Response('{"codigo":"LIMITE"}', { status: 429 }) : new Response(JSON.stringify(detalle()))))
    fila()
    await userEvent.click(flecha())
    const boton = await screen.findByRole('button', { name: 'Reintentar' })
    expect(panel()).not.toHaveTextContent('LIMITE')
    expect(pedidos).toHaveLength(1)

    await userEvent.click(boton)
    // El botón desaparece: el foco queda en el detalle y no se pierde.
    expect(panel()).toContainElement(document.activeElement as HTMLElement)
    expect(await screen.findByRole('tab', { name: 'Resumen' })).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    // Detalle fallido y reintentado: dos pedidos, más los rangos de Resumen (KAN-80).
    expect(pedidos.filter((p) => !p.url.endsWith('/rangos'))).toHaveLength(2)
  })

  it('al desmontar la fila se cancela el pedido en curso', async () => {
    const pedidos = api(() => new Promise<Response>(() => {}))
    const { unmount } = fila()
    await userEvent.click(flecha())
    expect(within(panel()).getByRole('status')).toHaveTextContent('Cargando')
    expect(pedidos[0].signal?.aborted).toBe(false)
    unmount()
    expect(pedidos[0].signal?.aborted).toBe(true)
  })

  it('dos Partidas abiertas a la vez no repiten ids y cada una tiene su pestaña', async () => {
    api()
    renderizar(
      <ol>
        <FilaPartida partida={partida()} jugador={{ nombre: 'Jugador Uno', etiqueta: 'LAS' }} region="la2" />
        <FilaPartida partida={partida({ id: 'LA2_2' })} jugador={{ nombre: 'Jugador Uno', etiqueta: 'LAS' }} region="la2" />
      </ol>,
    )
    for (const boton of screen.getAllByRole('button', { name: /^Detalle de la Partida/ })) await userEvent.click(boton)
    const rasgos = await screen.findAllByRole('tab', { name: 'Nota y rasgos' })
    expect(rasgos).toHaveLength(2)
    await userEvent.click(rasgos[0])

    const resumenes = screen.getAllByRole('tab', { name: 'Resumen' })
    expect(resumenes.map((r) => r.getAttribute('aria-selected'))).toEqual(['false', 'true'])
    const ids = [...document.querySelectorAll('[id]')].map((e) => e.id)
    expect(new Set(ids).size).toBe(ids.length)
  })
})
