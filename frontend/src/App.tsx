import { useState } from 'react'
import { createBrowserRouter, RouterProvider, type RouteObject } from 'react-router'
import { ProveedorIdioma } from './i18n/idioma'
import { Layout } from './Layout'
import { Inicio } from './paginas/Inicio'
import { NoEncontrada } from './paginas/NoEncontrada'
import { Perfil } from './paginas/Perfil'

export function rutas(retryDelaysMs?: readonly number[]): RouteObject[] {
  return [
    {
      element: <Layout retryDelaysMs={retryDelaysMs} />,
      children: [
        { index: true, element: <Inicio /> },
        { path: 'perfil/:region/:riotId', element: <Perfil /> },
        { path: '*', element: <NoEncontrada /> },
      ],
    },
  ]
}

type AppProps = {
  retryDelaysMs?: readonly number[]
}

export default function App({ retryDelaysMs }: AppProps) {
  // Un solo router por montaje: crearlo en cada render dejaría listeners de history colgados.
  const [router] = useState(() => createBrowserRouter(rutas(retryDelaysMs)))
  return (
    <ProveedorIdioma>
      <RouterProvider router={router} />
    </ProveedorIdioma>
  )
}
