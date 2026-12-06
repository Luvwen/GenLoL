import { render } from '@testing-library/react'
import type { ReactElement } from 'react'
import { MemoryRouter } from 'react-router'
import { ProveedorIdioma } from './i18n/idioma'

/** Renderiza con idioma y router, como en la app. */
export function renderizar(ui: ReactElement, { ruta = '/' }: { ruta?: string } = {}) {
  return render(
    <ProveedorIdioma>
      <MemoryRouter initialEntries={[ruta]}>{ui}</MemoryRouter>
    </ProveedorIdioma>,
  )
}
