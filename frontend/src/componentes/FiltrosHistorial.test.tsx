import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Catalogo } from '../api/dataDragon'
import { renderizar } from '../test-utils'
import { ProveedorCampeones } from './Campeon'
import { FiltrosHistorial } from './FiltrosHistorial'

const catalogo: Catalogo = new Map([[103, { nombre: 'Ahri', imagen: 'https://ddragon.leagueoflegends.com/cdn/26.23.1/img/champion/Ahri.png' }]])

describe('filtro de campeón con catálogo (KAN-48)', () => {
  it('un campeón de la URL que no está en el catálogo conserva su opción elegida', async () => {
    renderizar(
      <ProveedorCampeones cargar={async () => catalogo}>
        <FiltrosHistorial filtros={{ campeon: 99999 }} onCambio={() => {}} campeonesVistos={[]} masJugados={[]} />
      </ProveedorCampeones>,
    )
    const campo = screen.getByRole('combobox', { name: 'Campeón' })
    await vi.waitFor(() => expect(campo).toHaveValue('Campeón 99999'))
    await userEvent.click(campo)
    expect(screen.getByRole('option', { name: 'Ahri' })).toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'Campeón 99999' })).toHaveAttribute('aria-selected', 'true')
  })
})
