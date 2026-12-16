import { act, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes, useNavigate } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { BotonActualizar } from '../componentes/BotonActualizar'
import { FilaPartida } from '../componentes/FilaPartida'
import { partida, perfil } from '../test-datos'
import { renderizar } from '../test-utils'
import { Perfil, rutaDatosPerfil } from './Perfil'

type Respuesta = { estado?: number; cuerpo: unknown; headers?: Record<string, string> }

/** fetch simulado por método + ruta (sin el host). */
function api(rutas: Record<string, Respuesta | (() => Respuesta)>) {
  const fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    const clave = `${init?.method ?? 'GET'} ${new URL(url).pathname}${new URL(url).search}`
    const r = rutas[clave]
    if (!r) throw new Error(`sin simular: ${clave}`)
    const { estado = 200, cuerpo, headers } = typeof r === 'function' ? r() : r
    return new Response(JSON.stringify(cuerpo), { status: estado, headers })
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const RUTA = '/perfiles/la2/Jugador%20Uno-LAS'

/** Simula atrás/adelante del navegador: cambia la URL sin pasar por los botones de la pantalla. */
function IrA({ url }: { url: string }) {
  const navegar = useNavigate()
  return <button onClick={() => navegar(url)}>ir</button>
}

function renderizarPerfil(url = '/perfil/la2/Jugador%20Uno-LAS', irA?: string) {
  return renderizar(
    <Routes>
      <Route
        path="/perfil/:region/:riotId"
        {...rutaDatosPerfil}
        element={
          <>
            {irA && <IrA url={irA} />}
            <Perfil />
          </>
        }
      />
      <Route path="/partida/:id" element={<p>detalle</p>} />
    </Routes>,
    { ruta: url },
  )
}

const fila = (p = partida()) =>
  renderizar(
    <ol>
      <FilaPartida partida={p} />
    </ol>,
  )

describe('fila del historial', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('la fila lleva la clase de su resultado y de su decoración por Nota (KAN-59)', () => {
    const casos = [
      [partida({ gano: true, nota: 7 }), 'historial__item--victoria', null],
      [partida({ gano: false, nota: 8 }), 'historial__item--derrota', null],
      [partida({ estado: 'REMAKE', gano: false, nota: null, puesto: null }), 'historial__item--remake', null],
      [partida({ nota: 8.1 }), 'historial__item--victoria', 'historial__item--glow'],
      [partida({ nota: 9.5 }), 'historial__item--victoria', 'borde-excelencia'],
      [partida({ estado: 'ABANDONO', nota: 9.9, puesto: 10 }), 'historial__item--victoria', null],
    ] as const
    for (const [p, resultado, decoracion] of casos) {
      const { container, unmount } = fila(p)
      const li = container.querySelector('li')!
      expect(li).toHaveClass('historial__item', resultado)
      for (const clase of ['historial__item--glow', 'borde-excelencia']) {
        if (clase === decoracion) expect(li).toHaveClass(clase)
        else expect(li).not.toHaveClass(clase)
      }
      unmount()
    }
  })

  it('la Nota de la fila usa la escala de KAN-55 en el límite (9 → nivel 8, 8,99 → nivel 7)', () => {
    const { unmount } = fila(partida({ nota: 9 }))
    expect(screen.getByText('9,0').closest('.calificacion__nota')).toHaveClass('nivel-8')
    unmount()
    fila(partida({ nota: 8.99 }))
    expect(screen.getByText('9,0').closest('.calificacion__nota')).toHaveClass('nivel-7')
  })

  it('una Partida evaluable muestra Nota y Puesto, y nada del Desglose', () => {
    fila()
    const tarjeta = screen.getByRole('listitem')
    expect(within(tarjeta).getByText('7,9')).toBeInTheDocument()
    expect(within(tarjeta).getByText('Puesto 2')).toBeInTheDocument()
    expect(within(tarjeta).getByText('Victoria')).toBeInTheDocument()
    expect(within(tarjeta).getByText('8 / 2 / 11')).toBeInTheDocument()
    // Nada del Desglose: ni oro ni visión ni las referencias.
    expect(tarjeta).not.toHaveTextContent(/oro|visión|referencia/i)
  })

  it('ARAM, Arena y modos rotativos se muestran sin Nota', () => {
    fila(partida({ cola: { id: 450, nombre: 'ARAM', evaluable: false }, estado: 'COLA_NO_EVALUABLE', nota: null, puesto: null }))
    expect(screen.getByText('Sin Nota')).toBeInTheDocument()
    expect(screen.queryByText(/Puesto/)).not.toBeInTheDocument()
  })

  it('un Remake se identifica con su etiqueta y sin Nota', () => {
    fila(partida({ estado: 'REMAKE', gano: false, nota: null, puesto: null }))
    expect(screen.getAllByText('Remake')).toHaveLength(2)
    expect(screen.queryByText(/Puesto/)).not.toBeInTheDocument()
  })

  it('una Partida marcada lleva una marca visible y explicada', () => {
    fila(partida({ marcada: true }))
    const explicacion = /Partida con un Abandono/
    expect(screen.getByTitle(explicacion)).toBeInTheDocument()
    expect(screen.getByRole('listitem')).toHaveTextContent(explicacion)
  })

  it('si el usuario abandonó, se ve Abandono y no hay Nota', () => {
    fila(partida({ estado: 'ABANDONO', marcada: true, nota: null, puesto: null }))
    expect(screen.getByText('Abandono')).toBeInTheDocument()
    expect(screen.queryByText(/Puesto/)).not.toBeInTheDocument()
  })
})

describe('pantalla de Perfil', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('muestra la carga y después la cabecera y el historial', async () => {
    api({ [`GET ${RUTA}`]: { cuerpo: perfil() } })
    renderizarPerfil()

    expect(screen.getByRole('status')).toHaveTextContent('Cargando')
    expect(await screen.findByRole('heading', { name: 'Jugador Uno#LAS' })).toBeInTheDocument()
    // Los rangos del encabezado también son una lista: se cuentan solo las filas del historial.
    expect(document.querySelectorAll('.historial > li')).toHaveLength(1)
  })

  it('mantiene la grilla: columna lateral y principal dentro de .perfil__cuerpo (KAN-73)', async () => {
    api({ [`GET ${RUTA}`]: { cuerpo: perfil() } })
    renderizarPerfil()

    await screen.findByRole('heading', { name: 'Jugador Uno#LAS' })
    const cuerpo = document.querySelector('.perfil__cuerpo')!
    expect(cuerpo.closest('.perfil')).not.toBeNull()
    expect(cuerpo.children).toHaveLength(2)
    expect(cuerpo.children[0]).toHaveClass('lateral')
    expect(cuerpo.children[1]).toHaveClass('perfil__principal')
  })

  it('sin Partidas muestra el estado vacío', async () => {
    api({ [`GET ${RUTA}`]: { cuerpo: perfil({ historial: { items: [], pagina: 0, tamano: 20, hayMas: false } }) } })
    renderizarPerfil()

    expect(await screen.findByText(/Todavía no hay Partidas/)).toBeInTheDocument()
  })

  it('un error deja reintentar', async () => {
    let llamadas = 0
    api({ [`GET ${RUTA}`]: () => (++llamadas === 1 ? { estado: 502, cuerpo: { codigo: 'RIOT_NO_DISPONIBLE' } } : { cuerpo: perfil() }) })
    renderizarPerfil()

    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByRole('heading', { name: 'Jugador Uno#LAS' })).toBeInTheDocument()
  })

  it('URL con filtros fuera de las listas cerradas: se ignoran y se usa la página del Perfil', async () => {
    const pedidos = api({ [`GET ${RUTA}`]: { cuerpo: perfil() } })
    renderizarPerfil('/perfil/la2/Jugador%20Uno-LAS?cola=999&rol=%3Cscript%3E&campeon=0')

    expect(await screen.findByRole('tab', { name: 'Todas' })).toHaveAttribute('aria-selected', 'true')
    expect(document.querySelectorAll('.historial > li')).toHaveLength(1)
    expect(pedidos.mock.calls.some(([url]) => String(url).includes('/partidas'))).toBe(false)
  })
  it('Actualizar recarga el historial y avisa cuántas Partidas nuevas llegaron', async () => {
    let actualizado = false
    api({
      [`GET ${RUTA}`]: () => ({
        cuerpo: actualizado
          ? perfil({ historial: { items: [partida({ id: 'LA2_5' }), partida()], pagina: 0, tamano: 20, hayMas: false } })
          : perfil(),
      }),
      [`POST ${RUTA}/actualizar`]: () => {
        actualizado = true
        return { cuerpo: { partidasNuevas: 1, proximaActualizacion: new Date(Date.now() + 300_000).toISOString() } }
      },
    })
    renderizarPerfil()

    await userEvent.click(await screen.findByRole('button', { name: 'Actualizar' }))

    expect(await screen.findByText('Llegó 1 Partida nueva.')).toBeInTheDocument()
    await vi.waitFor(() => expect(document.querySelectorAll('.historial > li')).toHaveLength(2))
    expect(screen.getByRole('button', { name: 'Actualizar' })).toBeDisabled()
  })
})

/** IntersectionObserver simulado: verFinal() hace como si el centinela entrara en pantalla. */
class ObservadorFalso {
  static activos = new Set<ObservadorFalso>()
  private readonly callback: IntersectionObserverCallback
  constructor(callback: IntersectionObserverCallback) {
    this.callback = callback
  }
  observe() {
    ObservadorFalso.activos.add(this)
  }
  disconnect() {
    ObservadorFalso.activos.delete(this)
  }
  avisar() {
    this.callback([{ isIntersecting: true } as IntersectionObserverEntry], this as unknown as IntersectionObserver)
  }
}

const verFinal = () => act(() => [...ObservadorFalso.activos].forEach((o) => o.avisar()))
/** El centinela se conecta en un efecto: se espera a que esté observando antes de avisar. */
const conCentinela = () => vi.waitFor(() => expect(ObservadorFalso.activos.size).toBe(1))

const lote = (desde: number, n: number) =>
  Array.from({ length: n }, (_, i) => partida({ id: `LA2_${desde + i}`, gano: (desde + i) % 2 === 0, nota: 6, puesto: 4, duracionSegundos: 1000 + desde + i }))

const pagina = (items: ReturnType<typeof lote>, numero: number, hayMas: boolean) => ({ items, pagina: numero, tamano: 20, hayMas })
const filas = () => document.querySelectorAll('.historial > li')
/** La sección del historial: la columna lateral tiene sus propios errores y botones. */
const enHistorial = () => within(screen.getByRole('region', { name: 'Historial' }))
const llamadasA = (pedidos: ReturnType<typeof api>, fragmento: string) =>
  pedidos.mock.calls.filter(([url]) => String(url).includes(fragmento)).length

describe('historial con scroll infinito, filtros y resumen (KAN-48)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    ObservadorFalso.activos.clear()
  })

  it('al llegar al final suma 20 debajo sin repetir, recalcula el resumen y se detiene al final', async () => {
    vi.stubGlobal('IntersectionObserver', ObservadorFalso)
    let liberar: () => void = () => {}
    const pedidos = api({
      [`GET ${RUTA}`]: { cuerpo: perfil({ historial: pagina(lote(0, 20), 0, true) }) },
      // Entró una Partida nueva mientras tanto: la 19 se repite y no se muestra dos veces.
      [`GET ${RUTA}/partidas?pagina=1&tamano=20`]: { cuerpo: pagina(lote(19, 21), 1, true) },
      [`GET ${RUTA}/partidas?pagina=2&tamano=20`]: { cuerpo: pagina(lote(40, 5), 2, false) },
    })
    const fetchBase = vi.mocked(fetch).getMockImplementation()!
    vi.mocked(fetch).mockImplementation((url, init) =>
      String(url).includes('pagina=1')
        ? new Promise<Response>((r) => {
            liberar = () => r(fetchBase(url as string, init) as unknown as Response)
          })
        : fetchBase(url as string, init),
    )
    renderizarPerfil()

    expect(await screen.findByRole('heading', { name: 'Resumen de las 20 Partidas' })).toBeInTheDocument()
    expect(screen.getByText('10 V').closest('dd')).toHaveTextContent('10 V · 10 D')
    expect(screen.getByText(/^50\s?%$/)).toHaveClass('nivel-4')

    // Dos avisos seguidos mientras carga: un solo pedido.
    await conCentinela()
    verFinal()
    verFinal()
    expect(llamadasA(pedidos, 'pagina=1')).toBe(1)
    expect(screen.getByRole('button', { name: /Cargando más Partidas/ })).toHaveAttribute('aria-busy', 'true')
    liberar()

    expect(await screen.findByRole('heading', { name: 'Resumen de las 40 Partidas' })).toBeInTheDocument()
    expect(filas()).toHaveLength(40)
    expect(new Set([...filas()].map((li) => li.querySelector('.fila-partida__duracion')!.textContent)).size).toBe(40)

    await conCentinela()
    verFinal()
    expect(await screen.findByRole('heading', { name: 'Resumen de las 45 Partidas' })).toBeInTheDocument()
    expect(screen.getByText('23 V').closest('dd')).toHaveTextContent('23 V · 22 D')
    expect(screen.queryByRole('button', { name: 'Cargar más' })).not.toBeInTheDocument()
    expect(screen.getAllByText('No hay más Partidas.', { exact: false }).length).toBeGreaterThan(0)

    verFinal()
    expect(ObservadorFalso.activos.size).toBe(0)
    expect(llamadasA(pedidos, 'pagina=3')).toBe(0)
  })

  it('sin IntersectionObserver, "Cargar más" con el teclado hace lo mismo', async () => {
    vi.stubGlobal('IntersectionObserver', undefined)
    api({
      [`GET ${RUTA}`]: { cuerpo: perfil({ historial: pagina(lote(0, 20), 0, true) }) },
      [`GET ${RUTA}/partidas?pagina=1&tamano=20`]: { cuerpo: pagina(lote(20, 3), 1, false) },
    })
    renderizarPerfil()

    const boton = await screen.findByRole('button', { name: 'Cargar más' })
    boton.focus()
    await userEvent.keyboard('{Enter}')

    await vi.waitFor(() => expect(filas()).toHaveLength(23))
  })

  it('un 429 en la página siguiente muestra el error, no reintenta solo y deja reintentar', async () => {
    vi.stubGlobal('IntersectionObserver', ObservadorFalso)
    let llamadas = 0
    const pedidos = api({
      [`GET ${RUTA}`]: { cuerpo: perfil({ historial: pagina(lote(0, 20), 0, true) }) },
      [`GET ${RUTA}/partidas?pagina=1&tamano=20`]: () =>
        ++llamadas === 1
          ? { estado: 429, cuerpo: { codigo: 'DEMASIADAS_PETICIONES' }, headers: { 'Retry-After': '5' } }
          : { cuerpo: pagina(lote(20, 2), 1, false) },
    })
    renderizarPerfil()
    await screen.findByRole('heading', { name: 'Resumen de las 20 Partidas' })

    await conCentinela()
    verFinal()
    expect(await enHistorial().findByRole('alert')).toHaveTextContent('No pudimos cargar más Partidas')
    verFinal()
    verFinal()
    expect(llamadasA(pedidos, 'pagina=1')).toBe(1)
    expect(filas()).toHaveLength(20)

    await userEvent.click(enHistorial().getByRole('button', { name: 'Reintentar' }))
    await vi.waitFor(() => expect(filas()).toHaveLength(22))
  })

  it('una pestaña y un rol filtran combinados y reinician la lista; sin resultados, estado vacío', async () => {
    vi.stubGlobal('IntersectionObserver', ObservadorFalso)
    api({
      [`GET ${RUTA}`]: { cuerpo: perfil({ historial: pagina(lote(0, 20), 0, true) }) },
      [`GET ${RUTA}/partidas?pagina=1&tamano=20`]: { cuerpo: pagina(lote(20, 20), 1, true) },
      [`GET ${RUTA}/partidas?pagina=0&tamano=20&cola=440`]: {
        cuerpo: pagina([partida({ id: 'LA2_900', cola: { id: 440, nombre: 'Flex', evaluable: true } })], 0, false),
      },
      [`GET ${RUTA}/partidas?pagina=0&tamano=20&cola=440&rol=UTILITY`]: { cuerpo: pagina([], 0, false) },
    })
    renderizarPerfil()
    await screen.findByRole('heading', { name: 'Resumen de las 20 Partidas' })
    await conCentinela()
    verFinal()
    await vi.waitFor(() => expect(filas()).toHaveLength(40))

    await userEvent.click(screen.getByRole('tab', { name: 'Flex' }))

    expect(await screen.findByRole('heading', { name: 'Resumen de la Partida' })).toBeInTheDocument()
    expect(filas()).toHaveLength(1)
    expect(screen.getByRole('tab', { name: 'Flex' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('tabpanel')).toHaveAccessibleName('Flex')

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Rol' }), 'UTILITY')

    expect(await screen.findByText('No hay Partidas con estos filtros.')).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: /Resumen/ })).not.toBeInTheDocument()
  })

  it('dos filtros seguidos: gana el último aunque la respuesta del primero llegue después (KAN-65)', async () => {
    let soltarFlex: () => void = () => {}
    const json = (cuerpo: unknown) => new Response(JSON.stringify(cuerpo))
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init?: RequestInit) => {
        const u = new URL(url)
        const clave = `${init?.method ?? 'GET'} ${u.pathname}${u.search}`
        if (clave === `GET ${RUTA}`) return json(perfil())
        if (clave === `GET ${RUTA}/partidas?pagina=0&tamano=20&cola=440`) {
          // La primera página de Flex llega tarde, cuando ya se eligió también un rol (el doble no
          // atiende el abort: así se prueba que la respuesta de una clave vieja se descarta).
          await new Promise<void>((resolver) => (soltarFlex = resolver))
          return json(pagina([partida({ id: 'LA2_900', cola: { id: 440, nombre: 'Flex', evaluable: true } })], 0, false))
        }
        if (clave === `GET ${RUTA}/partidas?pagina=0&tamano=20&cola=440&rol=UTILITY`) return json(pagina([], 0, false))
        throw new Error(`sin simular: ${clave}`)
      }),
    )
    renderizarPerfil()
    await screen.findByRole('heading', { name: 'Resumen de la Partida' })

    await userEvent.click(screen.getByRole('tab', { name: 'Flex' }))
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Rol' }), 'UTILITY')

    expect(await screen.findByText('No hay Partidas con estos filtros.')).toBeInTheDocument()
    // Se espera a que la respuesta tardía se procese antes de afirmar.
    await act(async () => soltarFlex())
    expect(screen.getByText('No hay Partidas con estos filtros.')).toBeInTheDocument()
    expect(filas()).toHaveLength(0)
    expect(screen.getByRole('tab', { name: 'Flex' })).toHaveAttribute('aria-selected', 'true')
  })

  it('cambiar de pestaña mientras Actualizar recarga el Perfil no deja la lista cargando para siempre (KAN-62)', async () => {
    let getsPerfil = 0
    const json = (cuerpo: unknown) => Promise.resolve(new Response(JSON.stringify(cuerpo)))
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string, init?: RequestInit) => {
        const u = new URL(url)
        const clave = `${init?.method ?? 'GET'} ${u.pathname}${u.search}`
        if (clave === `GET ${RUTA}`) {
          getsPerfil++
          // La recarga de Actualizar queda en vuelo: la navegación de solo query la aborta.
          if (getsPerfil === 2)
            return new Promise<Response>((_resolver, rechazar) =>
              init!.signal!.addEventListener('abort', () => rechazar(new DOMException('abortado', 'AbortError'))),
            )
          return json(perfil())
        }
        if (clave === `POST ${RUTA}/actualizar`)
          return json({ partidasNuevas: 0, proximaActualizacion: new Date(Date.now() + 300_000).toISOString() })
        if (clave === `GET ${RUTA}/partidas?pagina=0&tamano=20&cola=440`)
          return json(pagina([partida({ id: 'LA2_900', cola: { id: 440, nombre: 'Flex', evaluable: true } })], 0, false))
        return Promise.reject(new Error(`sin simular: ${clave}`))
      }),
    )
    renderizarPerfil()
    await userEvent.click(await screen.findByRole('button', { name: 'Actualizar' }))
    await vi.waitFor(() => expect(getsPerfil).toBe(2))

    await userEvent.click(screen.getByRole('tab', { name: 'Flex' }))

    // La revalidación interrumpida se vuelve a pedir y la lista de Flex termina de cargar.
    expect(await screen.findByRole('heading', { name: 'Resumen de la Partida' })).toBeInTheDocument()
    expect(getsPerfil).toBe(3)
    expect(filas()).toHaveLength(1)
    expect(enHistorial().queryByText('Cargando…')).not.toBeInTheDocument()
  })

  it('elegir un campeón pide con campeon= y reinicia la lista; uno fuera del catálogo conserva su opción', async () => {
    vi.stubGlobal('IntersectionObserver', ObservadorFalso)
    const pedidos = api({
      [`GET ${RUTA}`]: { cuerpo: perfil({ historial: pagina([...lote(0, 19), partida({ id: 'LA2_77', campeonId: 64 })], 0, true) }) },
      [`GET ${RUTA}/partidas?pagina=1&tamano=20`]: { cuerpo: pagina(lote(20, 20), 1, true) },
      [`GET ${RUTA}/partidas?pagina=0&tamano=20&campeon=64`]: { cuerpo: pagina([partida({ id: 'LA2_77', campeonId: 64 })], 0, false) },
    })
    renderizarPerfil()
    await screen.findByRole('heading', { name: 'Resumen de las 20 Partidas' })
    await conCentinela()
    verFinal()
    await vi.waitFor(() => expect(filas()).toHaveLength(40))

    await userEvent.click(screen.getByRole('combobox', { name: 'Campeón' }))
    await userEvent.click(screen.getByRole('option', { name: 'Campeón 64' }))

    expect(await screen.findByRole('heading', { name: 'Resumen de la Partida' })).toBeInTheDocument()
    expect(filas()).toHaveLength(1)
    expect(llamadasA(pedidos, 'campeon=64')).toBe(1)
    expect(screen.getByRole('combobox', { name: 'Campeón' })).toHaveValue('Campeón 64')
  })

  it('si la primera página filtrada falla, se ve el error y se puede reintentar', async () => {
    let llamadas = 0
    api({
      [`GET ${RUTA}`]: { cuerpo: perfil() },
      [`GET ${RUTA}/partidas?pagina=0&tamano=20&campeon=103`]: () =>
        ++llamadas === 1 ? { estado: 503, cuerpo: { codigo: 'NO_DISPONIBLE' } } : { cuerpo: pagina(lote(0, 2), 0, false) },
    })
    renderizarPerfil('/perfil/la2/Jugador%20Uno-LAS?campeon=103')

    await screen.findByRole('heading', { name: 'Jugador Uno#LAS' })
    await userEvent.click(await enHistorial().findByRole('button', { name: 'Reintentar' }))

    await vi.waitFor(() => expect(filas()).toHaveLength(2))
  })

  it('las pestañas se recorren con flechas, Inicio y Fin', async () => {
    api({
      [`GET ${RUTA}`]: { cuerpo: perfil() },
      [`GET ${RUTA}/partidas?pagina=0&tamano=20&cola=420`]: { cuerpo: pagina(lote(0, 1), 0, false) },
      [`GET ${RUTA}/partidas?pagina=0&tamano=20&cola=450`]: { cuerpo: pagina(lote(0, 1), 0, false) },
    })
    renderizarPerfil()
    const todas = await screen.findByRole('tab', { name: 'Todas' })
    expect(screen.getAllByRole('tab').filter((t) => t.tabIndex === 0)).toEqual([todas])

    todas.focus()
    await userEvent.keyboard('{ArrowRight}')
    expect(screen.getByRole('tab', { name: 'Solo/Duo' })).toHaveFocus()
    expect(screen.getByRole('tab', { name: 'Solo/Duo' })).toHaveAttribute('aria-selected', 'true')

    await userEvent.keyboard('{End}')
    expect(screen.getByRole('tab', { name: 'ARAM' })).toHaveFocus()
    await userEvent.keyboard('{Home}')
    expect(screen.getByRole('tab', { name: 'Todas' })).toHaveAttribute('aria-selected', 'true')
  })
})

describe('botón Actualizar', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.useRealTimers()
  })

  const riotId = { nombre: 'Jugador Uno', etiqueta: 'LAS' }

  it('en carga queda ocupado', async () => {
    vi.stubGlobal('fetch', vi.fn(() => new Promise<Response>(() => {})))
    renderizar(<BotonActualizar region="la2" riotId={riotId} proximaActualizacion={null} onActualizado={() => {}} />)

    await userEvent.click(screen.getByRole('button', { name: 'Actualizar' }))

    expect(screen.getByRole('button', { name: 'Actualizando…' })).toHaveAttribute('aria-busy', 'true')
  })

  it('en cooldown queda deshabilitado con el tiempo del servidor y se habilita al vencer', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const proxima = new Date(Date.now() + 125_000).toISOString()
    renderizar(<BotonActualizar region="la2" riotId={riotId} proximaActualizacion={proxima} onActualizado={() => {}} />)

    expect(screen.getByRole('button', { name: 'Actualizar' })).toBeDisabled()
    expect(screen.getByText('Se puede volver a actualizar en 2:05.')).toBeInTheDocument()

    await act(() => vi.advanceTimersByTimeAsync(125_000))
    expect(screen.getByRole('button', { name: 'Actualizar' })).toBeEnabled()
  })

  it('con 429 toma el Retry-After; con otro error lo muestra y deja reintentar', async () => {
    let llamadas = 0
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        ++llamadas === 1
          ? new Response(JSON.stringify({ codigo: 'RIOT_NO_DISPONIBLE' }), { status: 502 })
          : new Response(JSON.stringify({ codigo: 'EN_ESPERA' }), { status: 429, headers: { 'Retry-After': '90' } }),
      ),
    )
    renderizar(<BotonActualizar region="la2" riotId={riotId} proximaActualizacion={null} onActualizado={() => {}} />)

    await userEvent.click(screen.getByRole('button', { name: 'Actualizar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos actualizar')

    await userEvent.click(screen.getByRole('button', { name: 'Actualizar' }))
    expect(await screen.findByText('Se puede volver a actualizar en 1:30.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Actualizar' })).toBeDisabled()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })
})

describe('filtro de campeón buscable (KAN-58)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('arriba van los más jugados de la pestaña activa (de /resumen) y en la URL queda solo el id', async () => {
    const pedidos = api({
      [`GET ${RUTA}`]: { cuerpo: perfil() },
      [`GET ${RUTA}/partidas?pagina=0&tamano=20&cola=440`]: {
        cuerpo: { items: [partida({ campeonId: 103 }), partida({ id: 'LA2_2', campeonId: 64 })], pagina: 0, tamano: 20, hayMas: false },
      },
      [`GET ${RUTA}/resumen?cola=440`]: { cuerpo: { campeones: [{ campeonId: 64 }], jugasteCon: [] } },
      [`GET ${RUTA}/partidas?pagina=0&tamano=20&cola=440&campeon=64`]: { cuerpo: { items: [partida({ id: 'LA2_2', campeonId: 64 })], pagina: 0, tamano: 20, hayMas: false } },
    })
    renderizarPerfil('/perfil/la2/Jugador%20Uno-LAS?cola=440')
    await screen.findByRole('heading', { name: 'Resumen de las 2 Partidas' })
    await vi.waitFor(() => expect(pedidos.mock.calls.some(([url]) => String(url).includes('/resumen?cola=440'))).toBe(true))

    await userEvent.click(screen.getByRole('combobox', { name: 'Campeón' }))
    const grupo = await screen.findByRole('group', { name: 'Más jugados' })
    expect(within(grupo).getAllByRole('option').map((o) => o.textContent)).toEqual(['Campeón 64'])
    await userEvent.click(within(grupo).getByRole('option', { name: 'Campeón 64' }))

    expect(await screen.findByRole('heading', { name: 'Resumen de la Partida' })).toBeInTheDocument()
    expect(pedidos.mock.calls.some(([url]) => String(url).includes('campeon=64'))).toBe(true)
  })

  it('al cambiar de pestaña se actualizan los más jugados, y ?campeon= precarga el campo', async () => {
    const dos = { items: [partida({ campeonId: 64 }), partida({ id: 'LA2_2', campeonId: 103 })], pagina: 0, tamano: 20, hayMas: false }
    api({
      [`GET ${RUTA}`]: { cuerpo: perfil({ historial: dos }) },
      [`GET ${RUTA}/partidas?pagina=0&tamano=20&campeon=64`]: { cuerpo: dos },
      [`GET ${RUTA}/partidas?pagina=0&tamano=20&cola=440&campeon=64`]: { cuerpo: dos },
      [`GET ${RUTA}/resumen`]: { cuerpo: { campeones: [{ campeonId: 64 }], jugasteCon: [] } },
      [`GET ${RUTA}/resumen?cola=440`]: { cuerpo: { campeones: [{ campeonId: 103 }], jugasteCon: [] } },
    })
    renderizarPerfil('/perfil/la2/Jugador%20Uno-LAS?campeon=64')
    const campo = await screen.findByRole('combobox', { name: 'Campeón' })
    await vi.waitFor(() => expect(campo).toHaveValue('Campeón 64'))

    const masJugados = async () => {
      await userEvent.click(campo)
      const nombres = within(await screen.findByRole('group', { name: 'Más jugados' }))
        .getAllByRole('option')
        .map((o) => o.textContent)
      await userEvent.keyboard('{Escape}')
      return nombres
    }
    await vi.waitFor(async () => expect(await masJugados()).toEqual(['Campeón 64']))

    await userEvent.click(screen.getByRole('tab', { name: 'Flex' }))
    await vi.waitFor(async () => expect(await masJugados()).toEqual(['Campeón 103']))
  })
})

describe('historial compacto (KAN-59)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('una lista mixta pone a cada fila su clase: victoria, derrota, Abandono con Nota alta sin glow y 9,5 con excelencia', async () => {
    const items = [
      partida({ id: 'LA2_1', gano: true, nota: 7.1 }),
      partida({ id: 'LA2_2', gano: false, nota: 8.4 }),
      partida({ id: 'LA2_3', gano: false, estado: 'ABANDONO', nota: 9.7, puesto: 10 }),
      partida({ id: 'LA2_4', gano: true, nota: 9.5, puesto: 1 }),
    ]
    api({ [`GET ${RUTA}`]: { cuerpo: perfil({ historial: { items, pagina: 0, tamano: 20, hayMas: false } }) } })
    renderizarPerfil()
    await screen.findByRole('heading', { name: 'Resumen de las 4 Partidas' })
    const filas = [...document.querySelectorAll('.historial > li')]
    expect(filas.map((li) => li.className)).toEqual([
      'historial__item historial__item--victoria',
      'historial__item historial__item--derrota historial__item--glow',
      'historial__item historial__item--derrota',
      'historial__item historial__item--victoria borde-excelencia',
    ])
  })
})
