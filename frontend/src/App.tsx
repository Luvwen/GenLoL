import { useState } from 'react'
import { createBrowserRouter, RouterProvider, type RouteObject } from 'react-router'
import { ProveedorIdioma } from './i18n/idioma'
import { ProveedorCampeones } from './componentes/Campeon'
import { Cargando } from './componentes/Estados'
import { ErrorRuta } from './componentes/ErrorRuta'
import { Layout } from './Layout'
import { Inicio } from './paginas/Inicio'
import { NoEncontrada } from './paginas/NoEncontrada'

/*
 * Code splitting por ruta (KAN-63): Inicio va en el bundle de entrada; el resto se descarga al
 * entrar. Mientras llega el código (y los datos del loader), SalidaConCarga muestra la carga; en la
 * primera visita directa a una de estas rutas, hydrateFallbackElement hace lo mismo.
 */
const perezosa = { hydrateFallbackElement: <Cargando /> }

export function rutas(retryDelaysMs?: readonly number[]): RouteObject[] {
  return [
    {
      element: <Layout retryDelaysMs={retryDelaysMs} />,
      children: [
        {
          // Si falla la carga de una página (su código no llegó), el error queda dentro del layout.
          errorElement: <ErrorRuta />,
          children: [
            { index: true, element: <Inicio /> },
            {
              path: 'perfil/:region/:riotId',
              ...perezosa,
              lazy: async () => {
                const { Perfil, rutaDatosPerfil } = await import('./paginas/Perfil')
                return { Component: Perfil, loader: rutaDatosPerfil.loader, shouldRevalidate: rutaDatosPerfil.shouldRevalidate }
              },
            },
            {
              path: 'perfil/:region/:riotId/personaje/:campeonId',
              ...perezosa,
              lazy: async () => {
                const { PerfilPersonaje, rutaDatosPersonaje } = await import('./paginas/PerfilPersonaje')
                return { Component: PerfilPersonaje, loader: rutaDatosPersonaje.loader, shouldRevalidate: rutaDatosPersonaje.shouldRevalidate }
              },
            },
            {
              path: 'partida/:id',
              ...perezosa,
              lazy: async () => {
                const { DetallePartida, rutaDatosPartida } = await import('./paginas/DetallePartida')
                return { Component: DetallePartida, loader: rutaDatosPartida.loader, shouldRevalidate: rutaDatosPartida.shouldRevalidate }
              },
            },
            {
              path: 'privacidad',
              ...perezosa,
              lazy: async () => {
                const { DocumentoLegal } = await import('./legal/DocumentoLegal')
                return { element: <DocumentoLegal documento="privacidad" /> }
              },
            },
            {
              path: 'terminos',
              ...perezosa,
              lazy: async () => {
                const { DocumentoLegal } = await import('./legal/DocumentoLegal')
                return { element: <DocumentoLegal documento="terminos" /> }
              },
            },
            {
              path: 'leaderboard',
              ...perezosa,
              lazy: async () => {
                const { Leaderboard } = await import('./paginas/Leaderboard')
                return { element: <Leaderboard /> }
              },
            },
            {
              path: 'campeones',
              ...perezosa,
              lazy: async () => {
                const { Campeones } = await import('./paginas/Campeones')
                return { element: <Campeones /> }
              },
            },
            {
              path: 'campeones/:campeonId',
              ...perezosa,
              lazy: async () => {
                const { PaginaCampeon } = await import('./paginas/PaginaCampeon')
                return { element: <PaginaCampeon /> }
              },
            },
            { path: '*', element: <NoEncontrada /> },
          ],
        },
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
