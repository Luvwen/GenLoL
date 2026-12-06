import { createBrowserRouter, RouterProvider, type RouteObject } from 'react-router'
import { ProveedorIdioma } from './i18n/idioma'
import { Layout } from './Layout'
import { Inicio } from './paginas/Inicio'
import { NoEncontrada } from './paginas/NoEncontrada'

export function rutas(retryDelaysMs?: readonly number[]): RouteObject[] {
  return [
    {
      element: <Layout retryDelaysMs={retryDelaysMs} />,
      children: [
        { index: true, element: <Inicio /> },
        { path: '*', element: <NoEncontrada /> },
      ],
    },
  ]
}

type AppProps = {
  retryDelaysMs?: readonly number[]
}

export default function App({ retryDelaysMs }: AppProps) {
  return (
    <ProveedorIdioma>
      <RouterProvider router={createBrowserRouter(rutas(retryDelaysMs))} />
    </ProveedorIdioma>
  )
}
