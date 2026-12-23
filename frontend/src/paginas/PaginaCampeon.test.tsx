import { act, fireEvent, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { reiniciarCatalogo, reiniciarHabilidades, reiniciarRecursos } from '../api/dataDragon'
import { ProveedorCampeones } from '../componentes/Campeon'
import { SelectorIdioma } from '../componentes/SelectorIdioma'
import { ProveedorIdioma } from '../i18n/idioma'
import { estadisticas, sinDatos } from '../test-campeones'
import { Campeones } from './Campeones'
import { PaginaCampeon } from './PaginaCampeon'

const json = (cuerpo: unknown, init?: ResponseInit) => new Response(JSON.stringify(cuerpo), init)
const png = (full: string) => ({ image: { full } })

/** Data Dragon mínimo, con los ids que usan las estadísticas de prueba. */
function dataDragon(url: string): Response {
  if (url.endsWith('versions.json')) return json(['26.23.1'])
  if (url.endsWith('/champion.json')) return json({ data: { Ahri: { key: '103', id: 'Ahri', name: 'Ahri' } } })
  if (url.endsWith('/champion/Ahri.json'))
    return json({ data: { Ahri: { spells: ['Orbe', 'Fuego', 'Encanto', 'Impulso'].map((name, i) => ({ name, ...png(`Ahri${i}.png`) })) } } })
  if (url.endsWith('item.json'))
    return json({
      data: Object.fromEntries(
        [1056, 2003, 6655, 3020, 4645, 3089, 3157, 1001, 1052, 3145].map((id) => [id, { name: `Item ${id}`, ...png(`${id}.png`) }]),
      ),
    })
  if (url.endsWith('summoner.json'))
    return json({ data: { F: { key: '4', name: 'Destello', ...png('f.png') }, I: { key: '14', name: 'Prender', ...png('i.png') } } })
  const runa = (id: number, name: string) => ({ id, name, icon: `perk-images/${id}.png` })
  return json([
    { ...runa(8100, 'Dominación'), slots: [[8112], [8139], [8138], [8135]].map(([id]) => ({ runes: [runa(id, `Runa ${id}`)] })) },
    { ...runa(8200, 'Brujería'), slots: [[8214], [8226], [8210], [8237]].map(([id]) => ({ runes: [runa(id, `Runa ${id}`)] })) },
  ])
}

type Responder = (url: URL, signal?: AbortSignal | null) => Response | Promise<Response>

let pedidos: string[]
let responder: Responder
let catalogoCaido: boolean

beforeEach(() => {
  pedidos = []
  catalogoCaido = false
  responder = () => json(estadisticas())
  vi.stubGlobal(
    'fetch',
    vi.fn(async (entrada: string, init?: RequestInit) => {
      if (entrada.startsWith('https://ddragon.')) return catalogoCaido ? new Response('', { status: 503 }) : dataDragon(entrada)
      const url = new URL(entrada, 'http://api.test')
      pedidos.push(`${url.pathname}${url.search}`)
      return responder(url, init?.signal)
    }),
  )
})

afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
  localStorage.clear()
  reiniciarCatalogo()
  reiniciarRecursos()
  reiniciarHabilidades()
})

function montar(ruta = '/campeones/103') {
  const router = createMemoryRouter(
    [
      { path: '/campeones', element: <Campeones /> },
      { path: '/campeones/:campeonId', element: <PaginaCampeon /> },
    ],
    { initialEntries: [ruta] },
  )
  render(
    <ProveedorIdioma>
      <ProveedorCampeones>
        <SelectorIdioma />
        <RouterProvider router={router} />
      </ProveedorCampeones>
    </ProveedorIdioma>,
  )
  return router
}

const panel = (nombre: string) => screen.findByRole('region', { name: nombre })
const posicion = (nombre: string) => screen.getByRole('radio', { name: nombre })
const rango = () => screen.getByRole('combobox', { name: 'Rango' })
const servidor = () => screen.getByRole('combobox', { name: 'Servidor' })
const cifras = () => document.querySelector('.ficha-campeon__cifras')!

describe('página del campeón (KAN-110): filtros', () => {
  it('sin filtros no envía parámetros y marca la posición que aplicó la API', async () => {
    montar()
    await panel('Runas')
    expect(pedidos).toEqual(['/campeones/103/estadisticas'])
    expect(posicion('Mid')).toBeChecked()
    expect(screen.getAllByRole('radio', { checked: true })).toHaveLength(1)
    expect(rango()).toHaveValue('')
    expect(servidor()).toHaveValue('')
  })

  it('con rol null en la respuesta no marca ninguna posición', async () => {
    responder = () => json(sinDatos())
    montar()
    await panel('Runas')
    expect(screen.queryByRole('radio', { checked: true })).not.toBeInTheDocument()
  })

  it('lee de la URL los tres filtros combinados, sin importar mayúsculas', async () => {
    montar('/campeones/103?rol=top&tier=Gold&region=LA2')
    await panel('Runas')
    expect(pedidos).toEqual(['/campeones/103/estadisticas?rol=TOP&tier=GOLD&region=la2'])
    expect(posicion('Top')).toBeChecked()
    expect(rango()).toHaveValue('GOLD')
    expect(servidor()).toHaveValue('la2')
  })

  it('un filtro inválido queda en su valor por defecto, no se envía ni se muestra', async () => {
    montar('/campeones/103?rol=SUP&tier=%3Cimg%3E&region=xx1')
    await panel('Runas')
    expect(pedidos).toEqual(['/campeones/103/estadisticas'])
    expect(rango()).toHaveValue('')
    expect(servidor()).toHaveValue('')
    expect(posicion('Mid')).toBeChecked()
    expect(document.body.innerHTML).not.toMatch(/SUP|xx1|&lt;img/)
  })

  it('cambiar un filtro agrega una entrada al historial sin saltar arriba, y Atrás lo recupera', async () => {
    const router = montar()
    await panel('Runas')
    await userEvent.selectOptions(rango(), 'DIAMOND')
    expect(router.state.historyAction).toBe('PUSH')
    expect(router.state.preventScrollReset).toBe(true)
    expect(router.state.location.search).toBe('?tier=DIAMOND')
    await userEvent.selectOptions(servidor(), 'kr')
    await userEvent.click(posicion('Jungla'))
    expect(router.state.location.search).toBe('?tier=DIAMOND&region=kr&rol=JUNGLE')
    await panel('Runas')
    expect(pedidos.at(-1)).toBe('/campeones/103/estadisticas?rol=JUNGLE&tier=DIAMOND&region=kr')
    await act(() => router.navigate(-1))
    expect(posicion('Mid')).toBeChecked()
    expect(servidor()).toHaveValue('kr')
  })

  it('mientras carga no quedan datos del filtro anterior y se mantiene la posición marcada', async () => {
    montar()
    await panel('Runas')
    responder = () => new Promise<Response>(() => {})
    await userEvent.selectOptions(rango(), 'IRON')
    expect(screen.queryByRole('region', { name: 'Runas' })).not.toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Cargando…')
    expect(cifras()).toHaveTextContent('Winrate–Partidas–Guardadas en GenLoL–Muestra Apex–')
    expect(screen.getByRole('heading', { level: 1, name: 'Ahri' })).toBeInTheDocument()
    expect(posicion('Mid')).toBeChecked()
  })

  it('al volver con Atrás a la URL sin posición, si el pedido falla no queda marcada la del filtro', async () => {
    const router = montar()
    await panel('Runas')
    responder = () => json(estadisticas({ rol: 'TOP' }))
    await userEvent.click(posicion('Top'))
    await panel('Runas')
    expect(posicion('Top')).toBeChecked()
    responder = () => new Response('', { status: 500 })
    await act(() => router.navigate(-1))
    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(posicion('Mid')).toBeChecked()
  })

  it('la posición marcada no pasa de un campeón a otro', async () => {
    catalogoCaido = true
    const router = montar()
    await panel('Runas')
    expect(posicion('Mid')).toBeChecked()
    responder = () => new Promise<Response>(() => {})
    await act(() => router.navigate('/campeones/1'))
    expect(screen.queryByRole('radio', { checked: true })).not.toBeInTheDocument()
  })

  it('descarta la respuesta vieja que llega después de la nueva', async () => {
    const pendientes: ((r: Response) => void)[] = []
    // El fetch de prueba ignora la señal: la respuesta abortada llega igual.
    responder = () => new Promise<Response>((resolver) => pendientes.push(resolver))
    montar()
    await screen.findByRole('combobox', { name: 'Rango' })
    await userEvent.selectOptions(rango(), 'GOLD')
    expect(pendientes).toHaveLength(2)
    await act(async () => pendientes[1](json(estadisticas({ partidas: 222, victorias: 111, winrate: 50 }))))
    await act(async () => pendientes[0](json(estadisticas({ partidas: 999, victorias: 999, winrate: 100 }))))
    expect(cifras()).toHaveTextContent('Partidas222')
    expect(cifras()).not.toHaveTextContent('999')
    expect(screen.getByRole('region', { name: 'Runas' })).toBeInTheDocument()
  })
})

describe('página del campeón (KAN-110): datos', () => {
  it('muestra el encabezado, la aclaración y winrate y cantidad en cada bloque', async () => {
    montar()
    const runas = await panel('Runas')
    expect(cifras()).toHaveTextContent('Winrate55,0%Partidas40Guardadas en GenLoL15Muestra Apex25')
    expect(cifras().querySelector('span')).toHaveClass('nivel-5')
    expect(
      screen.getByText('Partidas de Ranked Solo/Duo de todos los parches: las guardadas en GenLoL y una muestra de jugadores Apex.'),
    ).toBeInTheDocument()
    expect(runas).toHaveTextContent('61,1%de victorias18 de 37 partidas')
    expect(screen.getByRole('region', { name: 'Hechizos' })).toHaveTextContent('56,7%de victorias30 de 36 partidas')
    expect(screen.getByRole('region', { name: 'Habilidades' })).toHaveTextContent('52,0%de victorias25 de 35 partidas')
    const objetos = screen.getByRole('region', { name: 'Objetos' })
    expect(objetos).toHaveTextContent('54,5%de victorias22 de 34 partidas')
    expect(objetos).toHaveTextContent('66,7%de victorias12 de 31 partidas')
    expect(objetos).toHaveTextContent('60,0%20 partidas')
  })

  it('arma runas, hechizos, prioridad, grilla e ítems con los componentes compartidos', async () => {
    montar()
    const runas = await panel('Runas')
    expect(await within(runas).findByRole('img', { name: 'Runa 8112' })).toBeInTheDocument()
    expect(within(runas).getByText('Fragmentos')).toBeInTheDocument()
    const hechizos = screen.getByRole('region', { name: 'Hechizos' })
    expect(await within(hechizos).findByRole('img', { name: 'Destello' })).toBeInTheDocument()
    expect(hechizos).not.toHaveTextContent(/\b[DF]\b/)
    const habilidades = screen.getByRole('region', { name: 'Habilidades' })
    const pasos = within(habilidades).getAllByRole('listitem')
    await within(habilidades).findAllByRole('img', { name: 'Orbe' })
    expect(pasos.map((p) => p.textContent?.replace('>', '').trim())).toEqual(['Q', 'E', 'W'])
    const grilla = within(habilidades).getByRole('group', { name: 'Habilidad que más se sube en cada nivel' })
    expect(within(grilla).getAllByRole('columnheader')).toHaveLength(19)
    // 17 niveles con dato; el 18 (null) queda sin marcar.
    expect(grilla.querySelectorAll('.habilidades__subida')).toHaveLength(17)
    const objetos = screen.getByRole('region', { name: 'Objetos' })
    // Los repetidos se agrupan.
    expect(within(objetos).getAllByRole('img', { name: 'Item 2003' })).toHaveLength(1)
    expect(within(objetos).getByText('×2')).toBeInTheDocument()
    expect(objetos.querySelectorAll('.ficha-objetos__lista .ficha-objetos__flecha')).toHaveLength(6)
    expect(within(objetos).getByRole('heading', { name: '4.º objeto' })).toBeInTheDocument()
    for (const img of document.querySelectorAll('img')) expect(img).toHaveAttribute('referrerpolicy', 'no-referrer')
    expect(document.querySelector('[style]')).toBeNull()
  })

  it.each([
    [19, true],
    [20, false],
  ])('con %i partidas, muestra chica: %s', async (n, chica) => {
    const cuenta = { partidas: n, victorias: 10, winrate: 50 }
    const base = estadisticas()
    responder = () =>
      json(
        estadisticas({
          ...cuenta,
          partidasMuestra: 0,
          runas: { ...base.runas, ...cuenta },
          hechizos: null,
          habilidades: null,
          items: { completosDisponibles: true, opciones: [{ posicion: 4, partidasConDato: 30, items: [{ item: 3089, ...cuenta }] }] },
        }),
      )
    montar()
    await panel('Runas')
    // Encabezado, runas y la opción de ítem.
    expect(screen.queryAllByText('Muestra chica')).toHaveLength(chica ? 3 : 0)
  })

  it('sin partidas muestra el estado vacío, sin porcentajes ni íconos', async () => {
    responder = () => json(sinDatos())
    montar()
    await panel('Runas')
    // Runas, hechizos, habilidades, iniciales, cores y las tres posiciones.
    expect(screen.getAllByText('Sin partidas con estos filtros.')).toHaveLength(8)
    expect(cifras()).toHaveTextContent('Winrate–Partidas0Guardadas en GenLoL0Muestra Apex0')
    const bloques = document.querySelector('.ficha-campeon__bloques')!
    expect(bloques).not.toHaveTextContent('%')
    expect(bloques.querySelector('img, [role="img"], table')).toBeNull()
    expect(screen.queryByText('Muestra chica')).not.toBeInTheDocument()
    expect(screen.queryByText('Este dato no está disponible por ahora.')).not.toBeInTheDocument()
  })

  it('muestra hasta tres opciones, con winrate 0, y distingue no tener otras de no tener partidas', async () => {
    const opcion = (item: number, victorias: number, winrate: number) => ({ item, partidas: 20, victorias, winrate })
    const opciones = [
      { posicion: 4, partidasConDato: 60, items: [opcion(3089, 0, 0), opcion(3157, 10, 50), opcion(4645, 20, 100)] },
      { posicion: 5, partidasConDato: 3, items: [] },
      { posicion: 6, partidasConDato: 0, items: [] },
    ]
    responder = () => json(estadisticas({ items: { ...estadisticas().items, opciones } }))
    montar()
    const objetos = await panel('Objetos')
    expect(objetos.querySelectorAll('.ficha-opciones__opcion')).toHaveLength(3)
    expect(objetos).toHaveTextContent('4.º objeto0,0%20 partidas50,0%20 partidas100,0%20 partidas')
    expect(objetos).toHaveTextContent('5.º objetoSin otras opciones.')
    expect(objetos).toHaveTextContent('6.º objetoSin partidas con estos filtros.')
  })

  it('muestra los tres cores en orden, cada uno con sus objetos y sus cifras (KAN-117)', async () => {
    montar()
    const objetos = await panel('Objetos')
    await within(objetos).findAllByRole('img', { name: 'Item 6655' })
    const cores = [...objetos.querySelectorAll<HTMLElement>('.ficha-cores__core')]
    expect(cores.map((c) => within(c.querySelector<HTMLElement>('.ficha-objetos__lista')!).getAllByRole('img').map((i) => i.getAttribute('alt')))).toEqual([
      ['Item 6655', 'Item 3020', 'Item 4645'],
      ['Item 6655', 'Item 4645', 'Item 3020'],
      ['Item 3020', 'Item 6655', 'Item 3089'],
    ])
    expect(cores[0]).toHaveTextContent('66,7%de victorias12 de 31 partidasMuestra chica')
    expect(cores[1]).toHaveTextContent('42,9%de victorias7 de 31 partidasMuestra chica')
    expect(cores[2]).toHaveTextContent('0,0%de victorias1 de 31 partidasMuestra chica')
  })

  const caminos = (objetos: HTMLElement) =>
    [...objetos.querySelectorAll<HTMLElement>('.ficha-caminos__camino')].map((c) => [
      within(c).getAllByRole('img').map((i) => i.getAttribute('alt')?.replace('Item ', '')).join(' '),
      // Lo que se lee, sin las flechas decorativas.
      c.textContent?.replaceAll('→', ''),
    ])

  it('muestra cómo se arma cada objeto de cada core (KAN-118)', async () => {
    montar()
    const objetos = await panel('Objetos')
    await within(objetos).findAllByRole('img', { name: 'Item 3145' })
    const luden = ['3145 1052 1052 6655', '21 de 30 partidas']
    const botas = ['1001 3020', '14 de 29 partidasMuestra chica']
    const llama = ['4645', 'Se compra de una vez1 de 1 partidaMuestra chica']
    expect(caminos(objetos)).toEqual([luden, botas, llama, luden, llama, botas, botas, luden, ['3089', 'Se compra de una vez20 de 22 partidas']])
    expect(within(objetos).getAllByRole('list', { name: 'Orden de compra de los componentes' })).toHaveLength(3)
  })

  it('un camino ausente o mal formado queda no disponible sin tocar el core, en inglés (KAN-118)', async () => {
    localStorage.setItem('genlol.idioma', 'en')
    const base = estadisticas().items
    const malos = [
      { item: 6655, partidas: 31, partidasConDato: 30, componentes: [1001] },
      { item: 3020, partidas: 1, partidasConDato: 1, componentes: ['<b>'] },
      { item: 3089, partidas: 20, partidasConDato: 22, componentes: [] },
    ]
    responder = () => json(estadisticas({ items: { ...base, caminos: malos } }))
    montar()
    const objetos = await panel('Items')
    const no = 'Purchase order not available'
    expect(caminos(objetos).map(([, texto]) => texto)).toEqual([no, no, no, no, no, no, no, no, 'Bought all at once20 of 22 games'])
    expect(objetos.querySelector('.ficha-cores__core')).toHaveTextContent('66.7%win rate12 of 31 games')
  })

  it('desde 20 partidas un core no lleva muestra chica', async () => {
    const base = estadisticas().items
    const core = { ...base.cores.opciones[0], victorias: 10, winrate: 50 }
    const opciones = [
      { ...core, partidas: 20 },
      { ...core, items: [6655, 4645, 3020], partidas: 19 },
    ]
    responder = () => json(estadisticas({ items: { ...base, cores: { partidasConDato: 39, opciones } } }))
    montar()
    const cores = (await panel('Objetos')).querySelectorAll('.ficha-cores__core')
    expect(cores[0].querySelector('.ficha-resumen')).not.toHaveTextContent('Muestra chica')
    expect(cores[1].querySelector('.ficha-resumen')).toHaveTextContent('Muestra chica')
  })

  it('con menos de tres cores muestra los que hay, sin huecos', async () => {
    const base = estadisticas().items
    responder = () => json(estadisticas({ items: { ...base, cores: { ...base.cores, opciones: base.cores.opciones.slice(0, 2) } } }))
    montar()
    const objetos = await panel('Objetos')
    expect(objetos.querySelectorAll('.ficha-cores__core')).toHaveLength(2)
    expect(within(objetos).queryByText('Este dato no está disponible por ahora.')).not.toBeInTheDocument()
  })

  it('sin objetos completos en el servidor, cores y opciones dicen no disponible', async () => {
    responder = () => json(estadisticas({ items: { ...estadisticas().items, completosDisponibles: false, cores: null, opciones: null } }))
    montar()
    const objetos = await panel('Objetos')
    expect(within(objetos).getAllByText('Este dato no está disponible por ahora.')).toHaveLength(2)
    expect(within(objetos).queryByText('Sin partidas con estos filtros.')).not.toBeInTheDocument()
    expect(objetos).toHaveTextContent('22 de 34 partidas')
  })

  it('un bloque mal formado o ausente queda no disponible sin romper el resto', async () => {
    const base = estadisticas()
    responder = () =>
      json(
        estadisticas({
          rol: '<b>',
          runas: { ...base.runas, principales: ['javascript:alert(1)'] },
          hechizos: undefined,
          habilidades: { ...base.habilidades, niveles: [9] },
        }),
      )
    montar()
    for (const nombre of ['Runas', 'Hechizos', 'Habilidades']) {
      expect(await panel(nombre)).toHaveTextContent('Este dato no está disponible por ahora.')
    }
    expect(screen.getByRole('region', { name: 'Objetos' })).toHaveTextContent('66,7%')
    expect(document.body.innerHTML).not.toContain('javascript:')
    expect(screen.queryByRole('radio', { checked: true })).not.toBeInTheDocument()
  })

  it('un cuerpo irreconocible es un error', async () => {
    responder = () => json({ hola: 'mundo' })
    montar()
    expect(await screen.findByRole('alert')).toHaveTextContent('Algo salió mal')
    expect(screen.queryByRole('region', { name: 'Runas' })).not.toBeInTheDocument()
  })

  it('en inglés traduce la página', async () => {
    montar()
    await panel('Runas')
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(await panel('Runes')).toHaveTextContent('61.1%win rate18 of 37 games')
    const items = screen.getByRole('region', { name: 'Items' })
    expect(within(items).getByRole('heading', { name: 'First three completed items' })).toBeInTheDocument()
    expect(items.querySelector('.ficha-cores__core')).toHaveTextContent('66.7%win rate12 of 31 gamesSmall sample')
    expect(screen.getByRole('region', { name: 'Abilities' })).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Rank' })).toHaveDisplayValue('All ranks')
    expect(screen.getByRole('combobox', { name: 'Server' })).toBeInTheDocument()
    expect(screen.getByRole('radio', { name: 'Jungle' })).toBeInTheDocument()
    expect(cifras()).toHaveTextContent('Win rate55.0%Games40Stored in GenLoL15Apex sample25')
  })
})

describe('página del campeón (KAN-110): errores y navegación', () => {
  it.each([
    ['un 500', () => new Response('', { status: 500 })],
    ['la red caída', () => Promise.reject(new TypeError('sin red'))],
  ])('con %s muestra el error y Reintentar vuelve a pedir', async (_, falla) => {
    responder = falla
    montar()
    expect(await screen.findByRole('alert')).toHaveTextContent('Algo salió mal')
    expect(screen.getByRole('heading', { level: 1, name: 'Ahri' })).toBeInTheDocument()
    expect(rango()).toBeInTheDocument()
    responder = () => json(estadisticas())
    await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await panel('Runas')).toBeInTheDocument()
    expect(pedidos).toHaveLength(2)
  })

  it.each([
    [{ 'Retry-After': '30' }, 30],
    [{}, 60],
    [{ 'Retry-After': '999999' }, 3600],
  ] as [Record<string, string>, number][])('con 429 y cabeceras %j espera %i s antes de Reintentar', async (headers, segundos) => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    responder = () => json({ codigo: 'DEMASIADAS_PETICIONES' }, { status: 429, headers })
    montar()
    expect(await screen.findByRole('alert')).toHaveTextContent(`Probá de nuevo en ${segundos} s.`)
    // El temporizador se arma en un efecto: se lo deja correr antes de adelantar el reloj.
    await act(async () => {})
    const boton = screen.getByRole('button', { name: 'Reintentar' })
    expect(boton).toBeDisabled()
    act(() => void vi.advanceTimersByTime(segundos * 1000 - 5000))
    expect(boton).toBeDisabled()
    act(() => void vi.advanceTimersByTime(6000))
    expect(boton).toBeEnabled()
  })

  it.each(['0', '007', '1234567', 'abc', '103x'])('el id %s es inválido: no encontrado, sin pedir a la API', async (id) => {
    montar(`/campeones/${id}`)
    expect(screen.getByRole('heading', { name: 'No encontramos ese campeón.' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Todos los campeones' })).toHaveAttribute('href', '/campeones')
    expect(document.body.textContent).not.toContain(id === '0' ? '103' : id)
    expect(pedidos).toEqual([])
  })

  it('un campeón que no está en el catálogo es no encontrado aunque la API responda ceros', async () => {
    responder = () => json({ ...sinDatos(), campeonId: 999 })
    montar('/campeones/999')
    expect(await screen.findByRole('heading', { name: 'No encontramos ese campeón.' })).toBeInTheDocument()
    expect(screen.queryByRole('region')).not.toBeInTheDocument()
  })

  it('con el catálogo caído muestra los datos con "Campeón {id}"', async () => {
    catalogoCaido = true
    montar()
    expect(await screen.findByRole('heading', { level: 1, name: 'Campeón 103' })).toBeInTheDocument()
    expect(await panel('Runas')).toHaveTextContent('18 de 37 partidas')
  })

  it('el arte de fondo prueba la imagen alternativa y, si también falla, se quita', async () => {
    montar()
    await panel('Runas')
    const arte = () => document.querySelector('img.ficha-campeon__arte')
    expect(arte()).toHaveAttribute('src', 'https://ddragon.leagueoflegends.com/cdn/img/champion/centered/Ahri_0.jpg')
    expect(arte()).toHaveAttribute('alt', '')
    fireEvent.error(arte()!)
    expect(arte()).toHaveAttribute('src', 'https://ddragon.leagueoflegends.com/cdn/img/champion/splash/Ahri_0.jpg')
    fireEvent.error(arte()!)
    expect(arte()).toBeNull()
  })

  it('la cabecera dice la posición y los filtros aplicados, y muestra las habilidades', async () => {
    montar('/campeones/103?rol=TOP&tier=GOLD&region=la2')
    await panel('Runas')
    expect(document.querySelector('.ficha-campeon__contexto')).toHaveTextContent(/^Top, Oro, .*LAS/)
    const lista = await screen.findByRole('list', { name: 'Habilidades' })
    expect(within(lista).getAllByRole('img').map((i) => i.getAttribute('alt'))).toEqual(['Orbe', 'Fuego', 'Encanto', 'Impulso'])
  })

  it('un retrato roto deja un marcador', async () => {
    montar()
    await panel('Runas')
    fireEvent.error(document.querySelector('img.ficha-campeon__retrato')!)
    expect(screen.getByTestId('campeon-marcador')).toHaveClass('ficha-campeon__retrato')
  })

  it('un clic en la grilla abre las estadísticas del campeón', async () => {
    const router = montar('/campeones')
    await userEvent.click(await screen.findByRole('link', { name: 'Ahri' }))
    expect(router.state.location.pathname).toBe('/campeones/103')
    expect(await panel('Runas')).toBeInTheDocument()
  })
})

describe('página del campeón (KAN-116): categoría, pick rate y ban rate', () => {
  const medidas = () => document.querySelector('.ficha-medidas__lista')!
  const sinCategoria = (motivo: unknown) => ({ letra: null, puntaje: null, campeonesComparados: 3, usaBanRate: false, motivo })

  it('muestra las tres cifras con su respaldo, la aclaración y la explicación', async () => {
    montar()
    await panel('Runas')
    expect(medidas()).toHaveTextContent(
      'CategoríaA71,4 puntosEntre 24 campeones de la posiciónPick rate8,0%Sobre 1500 partidasBan rate12,5%25 de 200 partidas, en todas las posiciones',
    )
    expect(screen.getByText('Estas cifras salen de nuestra muestra y no representan a todo el juego.')).toBeVisible()
    const ayuda = screen.getByText('Cómo se calcula la categoría')
    expect(screen.getByText(/^S: 80 puntos o más/)).not.toBeVisible()
    await userEvent.click(ayuda)
    expect(screen.getByText(/^S: 80 puntos o más/)).toBeVisible()
    // Las tres salen del pedido de siempre.
    expect(pedidos).toHaveLength(1)
  })

  it.each([
    ['MUESTRA_INSUFICIENTE', 'Hacen falta al menos 20 partidas en la posición'],
    ['POCOS_COMPARABLES', 'Hay menos de 10 campeones para comparar en la posición'],
    ['NO_DISPONIBLE', 'Este dato no está disponible por ahora.'],
    ['OTRO', 'Este dato no está disponible por ahora.'],
  ])('sin categoría por %s dice el motivo', async (motivo, texto) => {
    responder = () => json(estadisticas({ categoria: sinCategoria(motivo) }))
    montar()
    await panel('Runas')
    expect(medidas()).toHaveTextContent(`CategoríaSin categoría${texto}Pick rate`)
    expect(document.querySelector('.ficha-medidas__letra')).toBeNull()
  })

  it('distingue ban rate 0 %, sin datos, filtro de rango y no disponible', async () => {
    const nulos = { banRate: null, partidasConBaneo: null, partidasConDatoDeBaneos: null }
    const casos: [Record<string, unknown>, string][] = [
      [{ banRate: 0, partidasConBaneo: 0, partidasConDatoDeBaneos: 200 }, '0,0%0 de 200 partidas, en todas las posiciones'],
      [{ banRate: 100, partidasConBaneo: 1, partidasConDatoDeBaneos: 1 }, '100,0%1 de 1 partida, en todas las posiciones'],
      [{ ...nulos, motivoSinBanRate: 'SIN_DATOS' }, '–Todavía no hay partidas con datos de baneos'],
      [{ ...nulos, motivoSinBanRate: 'FILTRO_DE_RANGO' }, '–No se calcula al filtrar por rango'],
      [{ ...nulos, motivoSinBanRate: 'NO_DISPONIBLE' }, '–Este dato no está disponible por ahora.'],
    ]
    const router = montar()
    for (const [i, [cambios, texto]] of casos.entries()) {
      responder = () => json(estadisticas(cambios))
      await act(() => router.navigate(`/campeones/103?rol=${['TOP', 'JUNGLE', 'MIDDLE', 'BOTTOM', 'UTILITY'][i]}`))
      await panel('Runas')
      expect(medidas().lastElementChild).toHaveTextContent(new RegExp(`^Ban rate${texto.replace(/[.]/g, '\\$&')}$`))
    }
  })

  it.each([
    [null, 'Sobre 1 partida'],
    ['GOLD', 'Por partida. Base: 1 participación del rango, 10 por partida'],
  ])('con una sola partida en la base del pick rate va en singular (rango %s)', async (tier, texto) => {
    responder = () => json(estadisticas({ tier, basePickRate: 1 }))
    montar(tier ? `/campeones/103?tier=${tier}` : undefined)
    await panel('Runas')
    expect(medidas().children[1]).toHaveTextContent(new RegExp(`${texto}$`))
  })

  it.each([
    ['ausentes', { pickRate: undefined, basePickRate: undefined, banRate: undefined, categoria: undefined }],
    ['mal formados', { pickRate: '8', banRate: 120, categoria: { letra: '<b>', puntaje: 90, campeonesComparados: 24, usaBanRate: true } }],
    ['incompletos', { pickRate: null, banRate: null, categoria: { letra: 'A', puntaje: 70, campeonesComparados: 24 } }],
    ['que no cuadran', { pickRate: 101, partidasConBaneo: 201, categoria: { letra: 'A', puntaje: null, campeonesComparados: 24, usaBanRate: true } }],
  ])('con los campos %s quedan no disponibles y el resto funciona', async (_, cambios) => {
    responder = () => json(estadisticas(cambios))
    montar()
    expect(await panel('Runas')).toHaveTextContent('18 de 37 partidas')
    const no = 'Este dato no está disponible por ahora.'
    expect(medidas()).toHaveTextContent(`CategoríaSin categoría${no}Pick rate–${no}Ban rate–${no}`)
    expect(cifras()).toHaveTextContent('Partidas40')
  })

  it('en inglés y con filtro de rango: textos, decimales y nada del filtro anterior mientras carga', async () => {
    localStorage.setItem('genlol.idioma', 'en')
    montar()
    await panel('Runes')
    expect(medidas()).toHaveTextContent('GradeA71.4 pointsAmong 24 champions in this positionPick rate8.0%Out of 1,500 games')
    let resolver: (r: Response) => void = () => {}
    responder = () => new Promise<Response>((r) => (resolver = r))
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Rank' }), 'GOLD')
    expect(medidas()).toHaveTextContent('Grade–Pick rate–Ban rate–')
    await act(async () =>
      resolver(
        json(
          estadisticas({
            tier: 'GOLD',
            banRate: null,
            partidasConBaneo: null,
            partidasConDatoDeBaneos: null,
            motivoSinBanRate: 'FILTRO_DE_RANGO',
            categoria: { letra: 'D', puntaje: 12, campeonesComparados: 11, usaBanRate: false, motivo: null },
          }),
        ),
      ),
    )
    expect(medidas()).toHaveTextContent(
      'GradeD12.0 pointsAmong 11 champions in this position, not counting ban ratePick rate8.0%Per game. Base: 1,500 appearances of this rank, 10 per gameBan rate–Not calculated when filtering by rank',
    )
  })
})
