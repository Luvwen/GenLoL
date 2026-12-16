import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import type { HabilidadesCampeon, Recurso } from '../api/dataDragon'
import type { Participante } from '../api/partidas'
import { en } from '../i18n/en'
import { build, participante } from '../test-datos'
import { renderizar } from '../test-utils'
import { BuildPartida } from './BuildPartida'
import { ProveedorRecursos } from './Recursos'

const recurso = (nombre: string): Recurso => ({ nombre, imagen: `https://ddragon.leagueoflegends.com/cdn/${encodeURIComponent(nombre)}.png` })
const RECURSOS = {
  items: new Map([[3089, recurso('Sombrero')], [1055, recurso('Espada de Doran')], [2003, recurso('Poción')]]),
  hechizos: new Map([[4, recurso('Destello')], [14, recurso('Prender')]]),
  runas: new Map([
    [8100, recurso('Dominación')], [8112, recurso('Electrocutar')], [8124, recurso('Depredador')], [8300, recurso('Inspiración')],
    [8304, recurso('Calzado mágico')], [8345, recurso('Entrega de galletas')], [8139, recurso('Sabor a sangre')], [8138, recurso('Cazador de ojos')],
    [8135, recurso('Cazador de tesoros')], [8126, recurso('Golpe bajo')], [8210, recurso('Trascendencia')], [8306, recurso('Hextech')],
    [8313, recurso('Triple tónico')],
  ]),
  arboles: new Map([
    [8100, [[8112, 8124], [8126, 8139], [8138, 8136], [8135, 8134]]],
    [8300, [[8306, 8304], [8304, 8313], [8345, 8313], [8347, 8410]]],
  ]),
}
const cargar = async () => RECURSOS
const HABILIDADES = [recurso('Orbe del engaño'), recurso('Fuego zorruno'), recurso('Encanto'), recurso('Impulso espiritual')]
const conHabilidades = vi.fn(async () => HABILIDADES)

async function mostrar(cambios: Partial<Participante> = {}, cargarHabilidades: () => Promise<HabilidadesCampeon> = conHabilidades) {
  renderizar(
    <ProveedorRecursos cargar={cargar}>
      <BuildPartida
        participante={participante(1, {
          items: [3089, null, null, null, null, null, null],
          hechizo1: 4,
          hechizo2: 14,
          runaPrincipal: 8112,
          estiloSecundario: 8300,
          build: build(),
          ...cambios,
        })}
        nivel={2}
        cargar={cargarHabilidades}
      />
    </ProveedorRecursos>,
  )
  return screen.findByRole('region', { name: 'Jugador Uno#LAS' })
}

describe('pestaña Build', () => {
  it('muestra ítems finales y hechizos', async () => {
    const tarjeta = await mostrar()
    expect(await within(tarjeta).findAllByRole('img', { name: 'Sombrero' })).not.toHaveLength(0)
    expect(within(tarjeta).getByRole('img', { name: 'Destello' })).toBeInTheDocument()
    expect(within(tarjeta).getByRole('img', { name: 'Prender' })).toBeInTheDocument()
  })

  it('muestra el árbol primario con clave y 3 filas, el secundario con 3 filas y 3 filas de fragmentos', async () => {
    const tarjeta = await mostrar({ build: build({ fragmentos: [5008, 5010, 5011] }) })
    expect(await within(tarjeta).findByText('Dominación')).toBeInTheDocument()
    const grupos = tarjeta.querySelectorAll('.build__arbol')
    expect(grupos).toHaveLength(3)
    expect(grupos[0].querySelectorAll('ul.build__fila')).toHaveLength(4)
    expect(grupos[0].querySelectorAll('.build__fila--clave')).toHaveLength(1)
    expect(grupos[1].querySelectorAll('ul.build__fila')).toHaveLength(3)
    expect(grupos[2].querySelectorAll('ul.build__fila')).toHaveLength(3)
  })

  it('las elegidas van a color con nombre y el resto atenuado y oculto a lectores', async () => {
    const tarjeta = await mostrar({ build: build({ fragmentos: [5008, 5010, 5011] }) })
    await within(tarjeta).findByText('Dominación')
    for (const nombre of ['Electrocutar', 'Sabor a sangre', 'Calzado mágico', 'Entrega de galletas', 'Fuerza adaptable', 'Velocidad de movimiento', 'Vida'])
      expect(within(tarjeta).getByRole('img', { name: nombre })).toBeInTheDocument()
    expect(within(tarjeta).queryByRole('img', { name: 'Depredador' })).not.toBeInTheDocument()
    expect(within(tarjeta).queryByRole('img', { name: 'Velocidad de ataque' })).not.toBeInTheDocument()
    const apagadas = tarjeta.querySelectorAll('.build__opcion--apagada')
    expect(apagadas.length).toBeGreaterThan(0)
    for (const li of apagadas) expect(li).toHaveAttribute('aria-hidden', 'true')
  })

  it('un fragmento de un parche viejo o desconocido se agrega a su fila como elegido', async () => {
    const tarjeta = await mostrar({ build: build({ fragmentos: [5008, 9999, 5002] }) })
    await within(tarjeta).findByText('Dominación')
    expect(within(tarjeta).getByRole('img', { name: 'Fragmento 9999' })).toBeInTheDocument()
    expect(within(tarjeta).getByRole('img', { name: 'Armadura' })).toBeInTheDocument()
    const filas = tarjeta.querySelectorAll('.build__arbol:last-child ul.build__fila')
    expect(filas[1].querySelectorAll('li')).toHaveLength(4)
    expect(filas[2].querySelectorAll('li')).toHaveLength(4)
  })

  it('sin árbol para el estilo, o con una runa fuera de él, muestra las elegidas como lista', async () => {
    const tarjeta = await mostrar({ build: build({ estiloPrincipal: 8100, runasPrincipales: [8112, 7777], runasSecundarias: [8304, 8345] }), estiloSecundario: 8999 })
    expect(await within(tarjeta).findByText('Dominación')).toBeInTheDocument()
    for (const texto of ['Electrocutar', 'Runa 7777', 'Calzado mágico', 'Entrega de galletas', 'Runa 8999'])
      expect(within(tarjeta).getByText(texto)).toBeInTheDocument()
    expect(tarjeta.querySelectorAll('.build__arbol')[0].querySelector('.build__fila')).toBeNull()
  })

  it('todas las imágenes de la pestaña salen de Data Dragon', async () => {
    const tarjeta = await mostrar({ build: build({ fragmentos: [5008, 5010, 5011] }) })
    await within(tarjeta).findByText('Dominación')
    const imagenes = [...tarjeta.querySelectorAll('img')]
    expect(imagenes.length).toBeGreaterThan(10)
    for (const img of imagenes) expect(img.getAttribute('src')).toMatch(/^https:\/\/ddragon\.leagueoflegends\.com\//)
  })

  it('agrupa las compras por minuto y las ventas lo dicen con texto', async () => {
    const tarjeta = await mostrar()
    const minuto = (n: number) => within(tarjeta).getByText(`Min ${n}`).closest('li')!
    expect(await within(minuto(0)).findAllByRole('img')).toHaveLength(2)
    expect(within(minuto(0)).queryByText('Venta')).not.toBeInTheDocument()
    expect(within(minuto(14)).getByText('Venta').closest('li')).toContainElement(within(minuto(14)).getByRole('img', { name: 'Espada de Doran' }))
  })

  it('la grilla es una tabla: filas Q, W, E y R, una subida por nivel', async () => {
    const tarjeta = await mostrar()
    const tabla = within(tarjeta).getByRole('table')
    expect(within(tabla).getAllByRole('rowheader').map((h) => h.textContent?.trim())).toEqual(['Q', 'W', 'E', 'R'])
    expect(within(tabla).getAllByRole('columnheader')).toHaveLength(19)
    const niveles = (fila: string) =>
      within(within(tabla).getByRole('rowheader', { name: new RegExp(`^${fila}`) }).closest('tr')!).getAllByRole('cell').map((c) => c.textContent).filter(Boolean)
    expect(niveles('Q')).toEqual(['1', '4', '5'])
    expect(niveles('R')).toEqual(['6'])
  })

  it('cada habilidad muestra su ícono de Data Dragon con texto alternativo y la letra (KAN-83)', async () => {
    conHabilidades.mockClear()
    const tarjeta = await mostrar()
    const filas = within(within(tarjeta).getByRole('table')).getAllByRole('rowheader')
    expect(await within(filas[0]).findByRole('img', { name: 'Orbe del engaño' })).toBeInTheDocument()
    expect(filas.map((f) => f.textContent?.trim())).toEqual(['Q', 'W', 'E', 'R'])
    expect(within(filas[3]).getByRole('img', { name: 'Impulso espiritual' })).toHaveAttribute('src', HABILIDADES[3].imagen)
    expect(filas[0]).toHaveAccessibleName('Q Orbe del engaño')
    expect(conHabilidades).toHaveBeenCalledWith('es', 101)
  })

  it('si falla la carga de las habilidades quedan solo las letras', async () => {
    const fallo = vi.fn(async () => {
      throw new Error('404')
    })
    const tarjeta = await mostrar({}, fallo)
    await waitFor(() => expect(fallo).toHaveBeenCalled())
    await act(async () => {})
    const filas = within(within(tarjeta).getByRole('table')).getAllByRole('rowheader')
    expect(filas.map((f) => f.textContent)).toEqual(['Q', 'W', 'E', 'R'])
    expect(within(filas[0]).queryByRole('img')).not.toBeInTheDocument()
  })

  it('una habilidad mal formada o con la imagen rota cae a su letra', async () => {
    const tarjeta = await mostrar({}, async () => [null, ...HABILIDADES.slice(1)])
    const filas = within(within(tarjeta).getByRole('table')).getAllByRole('rowheader')
    const icono = await within(filas[1]).findByRole('img', { name: 'Fuego zorruno' })
    expect(within(filas[0]).queryByRole('img')).not.toBeInTheDocument()
    fireEvent.error(icono)
    expect(within(filas[1]).queryByRole('img')).not.toBeInTheDocument()
    expect(filas[1].textContent).toBe('W')
  })

  it('sin build se ve lo guardado y el aviso', async () => {
    const tarjeta = await mostrar({ build: null })
    expect(await within(tarjeta).findByRole('img', { name: 'Sombrero' })).toBeInTheDocument()
    expect(await within(tarjeta).findByText('Electrocutar')).toBeInTheDocument()
    expect(within(tarjeta).getByText(/faltan las runas completas/)).toBeInTheDocument()
    expect(within(tarjeta).queryByRole('table')).not.toBeInTheDocument()
  })

  it('con runas pero sin cronología, cada parte que falta lo dice', async () => {
    const tarjeta = await mostrar({ build: build({ compras: null, habilidades: null }) })
    expect(within(tarjeta).getByText('Sin datos de compras.')).toBeInTheDocument()
    expect(within(tarjeta).getByText('Sin datos de habilidades.')).toBeInTheDocument()
  })

  it('no haber comprado nada no es lo mismo que no tener el dato', async () => {
    const tarjeta = await mostrar({ build: build({ compras: [], habilidades: [] }) })
    expect(within(tarjeta).getByText('No compró objetos.')).toBeInTheDocument()
    expect(within(tarjeta).getByText('No subió habilidades.')).toBeInTheDocument()
  })

  it('si faltan runas, muestra la clave guardada y lo avisa', async () => {
    const tarjeta = await mostrar({ build: build({ runasPrincipales: null }) })
    expect(await within(tarjeta).findByRole('img', { name: 'Electrocutar' })).toBeInTheDocument()
    expect(within(tarjeta).getByText('Faltan datos de las runas de esta Partida.')).toBeInTheDocument()
  })

  it('en inglés los textos salen del diccionario EN, incluidos los fragmentos', async () => {
    localStorage.setItem('genlol.idioma', 'en')
    const tarjeta = await mostrar()
    for (const clave of ['build.items', 'build.compras', 'build.habilidades', 'build.venta'] as const)
      expect(within(tarjeta).getByText(en[clave])).toBeInTheDocument()
    expect(within(tarjeta).getByRole('img', { name: en['build.fragmento.vida'] })).toBeInTheDocument()
  })
})
