import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { Recurso } from '../api/dataDragon'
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
  runas: new Map([[8100, recurso('Dominación')], [8112, recurso('Electrocutar')], [8300, recurso('Inspiración')], [8304, recurso('Calzado mágico')]]),
}
const cargar = async () => RECURSOS

async function mostrar(cambios: Partial<Participante> = {}) {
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

  it('muestra los dos árboles de runas y los fragmentos; un id desconocido no rompe nada', async () => {
    const tarjeta = await mostrar({ build: build({ fragmentos: [5008, 9999, 5011] }) })
    expect(await within(tarjeta).findByText('Dominación')).toBeInTheDocument()
    for (const texto of ['Electrocutar', 'Inspiración', 'Calzado mágico', 'Runa 8139', 'Fuerza adaptable', 'Fragmento 9999', 'Vida'])
      expect(within(tarjeta).getByText(texto)).toBeInTheDocument()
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
    expect(within(tabla).getAllByRole('rowheader').map((h) => h.textContent)).toEqual(['Q', 'W', 'E', 'R'])
    expect(within(tabla).getAllByRole('columnheader')).toHaveLength(19)
    const niveles = (fila: string) =>
      within(within(tabla).getByRole('rowheader', { name: fila }).closest('tr')!).getAllByRole('cell').map((c) => c.textContent).filter(Boolean)
    expect(niveles('Q')).toEqual(['1', '4', '5'])
    expect(niveles('R')).toEqual(['6'])
  })

  it('sin build se ve lo guardado y el aviso', async () => {
    const tarjeta = await mostrar({ build: null })
    expect(await within(tarjeta).findByRole('img', { name: 'Sombrero' })).toBeInTheDocument()
    expect(within(tarjeta).getByText('Electrocutar')).toBeInTheDocument()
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
    expect(await within(tarjeta).findByText('Electrocutar')).toBeInTheDocument()
    expect(within(tarjeta).getByText('Faltan datos de las runas de esta Partida.')).toBeInTheDocument()
  })

  it('en inglés los textos salen del diccionario EN, incluidos los fragmentos', async () => {
    localStorage.setItem('genlol.idioma', 'en')
    const tarjeta = await mostrar()
    for (const clave of ['build.items', 'build.compras', 'build.habilidades', 'build.fragmento.vida', 'build.venta'] as const)
      expect(within(tarjeta).getByText(en[clave])).toBeInTheDocument()
  })
})
