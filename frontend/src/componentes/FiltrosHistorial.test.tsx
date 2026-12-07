import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { Catalogo } from '../api/dataDragon'
import { renderizar } from '../test-utils'
import { ProveedorCampeones } from './Campeon'
import { FiltrosHistorial } from './FiltrosHistorial'

const catalogo: Catalogo = new Map([[103, { nombre: 'Ahri', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/Ahri.png' }]])

describe('filtro de campeón con catálogo (KAN-48)', () => {
  it('un campeón de la URL que no está en el catálogo conserva su opción elegida', async () => {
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
