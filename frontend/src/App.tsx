import { useState } from 'react'
import { createBrowserRouter, RouterProvider, type RouteObject } from 'react-router'
import { ProveedorIdioma } from './i18n/idioma'
import { ProveedorCampeones } from './componentes/Campeon'
import { Layout } from './Layout'
import { DocumentoLegal } from './legal/DocumentoLegal'
import { Inicio } from './paginas/Inicio'
import { NoEncontrada } from './paginas/NoEncontrada'
import { DetallePartida, rutaDatosPartida } from './paginas/DetallePartida'
import { Perfil, rutaDatosPerfil } from './paginas/Perfil'
import { PerfilPersonaje, rutaDatosPersonaje } from './paginas/PerfilPersonaje'

export function rutas(retryDelaysMs?: readonly number[]): RouteObject[] {
  return [
    {
      element: <Layout retryDelaysMs={retryDelaysMs} />,
      children: [
        { index: true, element: <Inicio /> },
        { path: 'perfil/:region/:riotId', element: <Perfil />, ...rutaDatosPerfil },
        { path: 'perfil/:region/:riotId/personaje/:campeonId', element: <PerfilPersonaje />, ...rutaDatosPersonaje },
        { path: 'partida/:id', element: <DetallePartida />, ...rutaDatosPartida },
        { path: 'privacidad', element: <DocumentoLegal documento="privacidad" /> },
        { path: 'terminos', element: <DocumentoLegal documento="terminos" /> },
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
      <ProveedorCampeones>
        <RouterProvider router={router} />
      </ProveedorCampeones>
    </ProveedorIdioma>
  )
}
