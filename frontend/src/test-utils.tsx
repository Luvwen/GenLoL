import { render } from '@testing-library/react'
import type { ReactElement } from 'react'
import { createMemoryRouter, createRoutesFromElements, MemoryRouter, RouterProvider, Routes } from 'react-router'
import { ProveedorIdioma } from './i18n/idioma'

/**
 * Renderiza con idioma y router, como en la app. Un `<Routes>` se monta como router de datos (los
 * loaders de sus rutas corren, igual que con createBrowserRouter); cualquier otra UI, con MemoryRouter.
 */
export function renderizar(ui: ReactElement, { ruta = '/' }: { ruta?: string } = {}) {
  if (ui.type === Routes) {
    const { children } = ui.props as { children: ReactElement | ReactElement[] }
    const router = createMemoryRouter(createRoutesFromElements(children), { initialEntries: [ruta] })
    return render(
      <ProveedorIdioma>
        <RouterProvider router={router} />
      </ProveedorIdioma>,
    )
  }
  return render(
    <ProveedorIdioma>
      <MemoryRouter initialEntries={[ruta]}>{ui}</MemoryRouter>
    </ProveedorIdioma>,
  )
}
