import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import axe from 'axe-core'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { SelectorIdioma } from '../componentes/SelectorIdioma'
import { ProveedorIdioma } from '../i18n/idioma'
import { Layout } from '../Layout'
import { renderizar } from '../test-utils'
import { DocumentoLegal } from './DocumentoLegal'
import { DOCUMENTOS, EMAIL_CONTACTO, type Documento } from './textos'

const AVISO_ES =
  'GenLoL no está respaldado por Riot Games y no refleja las opiniones de Riot Games ni de nadie involucrado oficialmente en la producción o gestión de las propiedades de Riot Games. Riot Games y todas las propiedades asociadas son marcas comerciales o marcas registradas de Riot Games, Inc.'
// Texto exacto de las Developer Policies de Riot.
const AVISO_EN =
  "GenLoL isn't endorsed by Riot Games and doesn't reflect the views or opinions of Riot Games or anyone officially involved in producing or managing Riot Games properties. Riot Games, and all associated properties are trademarks or registered trademarks of Riot Games, Inc."

/** Con data router: el Layout usa ScrollRestoration. */
const app = (ruta = '/') =>
  render(
    <ProveedorIdioma>
      <RouterProvider
        router={createMemoryRouter(
          [
            {
              element: <Layout retryDelaysMs={[]} />,
              children: [
                { index: true, element: <p>inicio</p> },
                { path: 'privacidad', element: <DocumentoLegal documento="privacidad" /> },
                { path: 'terminos', element: <DocumentoLegal documento="terminos" /> },
              ],
            },
          ],
          { initialEntries: [ruta] },
        )}
      />
    </ProveedorIdioma>,
  )

const sinContraste = { rules: { 'color-contrast': { enabled: false } } }

describe('aviso legal, privacidad y términos', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ status: 'UP' }))))
    vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('el pie muestra el aviso de Riot en ES y EN con el texto exigido', async () => {
    app()
    expect(screen.getByText(AVISO_ES)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(screen.getByText(AVISO_EN)).toBeInTheDocument()
  })

  it('el pie enlaza a privacidad y términos y las páginas cargan', async () => {
    app()
    const pie = screen.getByRole('navigation', { name: 'Información legal' })

    await userEvent.click(within(pie).getByRole('link', { name: 'Privacidad' }))
    expect(screen.getByRole('heading', { level: 1, name: 'Política de privacidad' })).toBeInTheDocument()

    await userEvent.click(within(pie).getByRole('link', { name: 'Términos' }))
    expect(screen.getByRole('heading', { level: 1, name: 'Términos de uso' })).toBeInTheDocument()
  })

  it('la privacidad dice qué datos se tratan, para qué, cuánto tiempo y cómo pedir la baja, con el correo enlazado', () => {
    const { container } = app('/privacidad')

    for (const titulo of ['Qué datos tratamos', 'Para qué los usamos', 'Cuánto tiempo los guardamos', 'Tus derechos y cómo eliminar un Perfil']) {
      expect(screen.getByRole('heading', { level: 2, name: titulo })).toBeInTheDocument()
    }
    expect(screen.getByText(/No hay un plazo fijo/)).toBeInTheDocument()
    const correos = screen.getAllByRole('link', { name: EMAIL_CONTACTO })
    expect(correos.length).toBeGreaterThan(0)
    for (const correo of correos) expect(correo).toHaveAttribute('href', `mailto:${EMAIL_CONTACTO}`)
    expect(container.textContent).not.toContain('{email}')
  })

  it('la privacidad cubre a los jugadores del ranking que no usaron GenLoL, en ES y EN (KAN-94)', async () => {
    app('/privacidad')
    expect(screen.getByRole('heading', { level: 2, name: 'Ranking y jugadores que no usaron GenLoL' })).toBeInTheDocument()
    for (const texto of [/Master, Grandmaster y Challenger/, /El PUUID, que usamos internamente/, /ícono de invocador/, /victorias y derrotas en las colas Solo\/Duo y Flex/, /participantes de sus partidas/, /Los roles y los campeones más jugados, calculados de sus últimas 10 partidas ranked/, /se reemplazan en cada actualización/, /que te excluyamos o que corrijamos/]) {
      expect(screen.getByText(texto)).toBeInTheDocument()
    }

    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(screen.getByRole('heading', { level: 2, name: 'Leaderboard and players who never used GenLoL' })).toBeInTheDocument()
    for (const texto of [/Master, Grandmaster and Challenger/, /The PUUID, which we use internally/, /summoner icon/, /wins and losses in the Solo\/Duo and Flex queues/, /participants in its matches/, /The most played roles and champions, calculated from their last 10 ranked matches/, /replaced on every update/, /exclude you or correct your data/]) {
      expect(screen.getByText(texto)).toBeInTheDocument()
    }
  })

  it('la privacidad explica la muestra de partidas para las estadísticas de campeones, en ES y EN (KAN-111)', async () => {
    app('/privacidad')
    expect(screen.getByRole('heading', { level: 2, name: 'Partidas analizadas para las estadísticas de campeones' })).toBeInTheDocument()
    for (const texto of [/sus 10 participantes, aunque nunca hayan usado GenLoL/, /Campeón, posición y resultado/, /Tier, si está en el ranking/, /Runas, hechizos de invocador, orden de habilidades, y compras y ventas de objetos con su momento/, /No guardamos su Riot ID ni su PUUID.*se podría averiguar en Riot quién la jugó/, /Hay un tope de cantidad/, /la baja alcanza las partidas que Riot todavía devuelve/, /una partida que borremos puede volver a guardarse si vos u otro participante del ranking la tienen entre sus últimas partidas; si ocurre, podés volver a pedir la eliminación/, /el ranking y las estadísticas de campeones en este sitio/]) {
      expect(screen.getByText(texto)).toBeInTheDocument()
    }
    expect(screen.queryByText(/no guardamos nada más|anónim/i)).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(screen.getByRole('heading', { level: 2, name: 'Matches analyzed for champion statistics' })).toBeInTheDocument()
    for (const texto of [/all 10 participants, even if they never used GenLoL/, /Champion, position and result/, /Tier, if they are on the leaderboard/, /Runes, summoner spells, skill order, and item purchases and sales with their timing/, /We do not store their Riot ID or PUUID.*could be used to find out from Riot who played it/, /There is a cap on how many we keep/, /deletion covers the matches Riot still returns/, /a match we delete may be stored again if you or another leaderboard participant have it among your latest matches; if that happens, you can ask for deletion again/, /leaderboard and champion statistics on this site/]) {
      expect(screen.getByText(texto)).toBeInTheDocument()
    }
    expect(screen.queryByText(/we store nothing else|anonym/i)).not.toBeInTheDocument()
  })

  it('la privacidad describe los datos de la v2 en ES y EN: rango e historial, ícono, build, otros jugadores y almacenamiento local (KAN-43)', async () => {
    app('/privacidad')
    expect(screen.getByRole('heading', { level: 2, name: 'Qué mostramos de los demás jugadores' })).toBeInTheDocument()
    for (const texto of [/Cada vez que lo consultamos y cambió respecto del anterior guardamos un registro nuevo/, /El ícono y el nivel de invocador del Perfil/, /las compras y ventas de objetos con su momento, el orden de habilidades/, /"Jugaste con"/, /"duo probable"/, /tus búsquedas recientes \(podés borrarlas con "Borrar recientes"\)/, /objetos, hechizos y runas de Data Dragon/, /no lo combinamos con datos de otras fuentes/, /su historial de rangos y las partidas guardadas en las que participó, con los objetos/]) {
      expect(screen.getByText(texto)).toBeInTheDocument()
    }
    expect(screen.queryByText(/no armamos perfiles de personas/)).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(screen.getByRole('heading', { level: 2, name: 'What we show about other players' })).toBeInTheDocument()
    for (const texto of [/Each time we fetch it and it changed since the previous one/, /The profile icon and summoner level/, /item purchases and sales with their timing, skill order/, /"Played with"/, /"probable duo"/, /your recent searches \(you can remove them with "Clear recent"\)/, /items, spells and runes from Data Dragon/, /we do not combine it with data from other sources/, /its rank history and the stored matches it took part in, with their items/]) {
      expect(screen.getByText(texto)).toBeInTheDocument()
    }
  })

  it('la retención no declara plazos nuevos y la fecha de actualización coincide en ES y EN (KAN-43)', () => {
    for (const idioma of ['es', 'en'] as const) {
      const texto = DOCUMENTOS[idioma].privacidad.secciones.flatMap((s) => [...s.parrafos, ...(s.lista ?? [])]).join(' ')
      expect(texto).not.toMatch(/\b\d+\s*(días|meses|años|days|months|years)\b/)
    }
    expect(DOCUMENTOS.es.privacidad.actualizado).toContain('23 de diciembre de 2026')
    expect(DOCUMENTOS.en.privacidad.actualizado).toContain('December 23, 2026')
  })

  it('cambia de idioma en caliente', async () => {
    renderizar(
      <>
        <SelectorIdioma />
        <DocumentoLegal documento="terminos" />
      </>,
    )
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    expect(screen.getByRole('heading', { level: 1, name: 'Terms of use' })).toBeInTheDocument()
  })

  it('ES y EN tienen la misma estructura y ningún texto vacío', () => {
    const forma = (d: Documento) => d.secciones.map((s) => [s.parrafos.length, s.lista?.length ?? 0])
    for (const clave of ['privacidad', 'terminos'] as const) {
      const es = DOCUMENTOS.es[clave]
      const en = DOCUMENTOS.en[clave]
      expect(forma(en)).toEqual(forma(es))
      const textos = (d: Documento) => [d.titulo, d.actualizado, ...d.secciones.flatMap((s) => [s.titulo, ...s.parrafos, ...(s.lista ?? [])])]
      for (const texto of [...textos(es), ...textos(en)]) expect(texto.trim()).not.toBe('')
      // El correo de contacto aparece en las dos versiones.
      expect(textos(es).some((t) => t.includes('{email}'))).toBe(true)
      expect(textos(en).some((t) => t.includes('{email}'))).toBe(true)
    }
  })

  it('las páginas legales pasan axe', async () => {
    const { container } = app('/privacidad')
    expect((await axe.run(container, sinContraste)).violations).toEqual([])
  })
})
