import { useId, type ReactNode } from 'react'
import type { EventoItem, Participante } from '../api/partidas'
import { comprasPorMinuto, revisarBuild } from '../build'
import { useIdioma } from '../i18n/idioma'
import { Arbol, Fragmentos } from './Arboles'
import { QuienJugador } from './QuienJugador'
import { IconoRecurso } from './Recursos'
import { TablaHabilidades, useHabilidadesCampeon, type CargarHabilidades } from './TablaHabilidades'
import { Tarjeta } from './Tarjeta'

const SLOTS = 7

/**
 * Build de un Participante (KAN-70): ítems finales, hechizos, runas, compras por minuto y habilidades
 * por nivel. Sin `build` (Partida anterior a KAN-69) se ve lo ya guardado y un aviso.
 */
export function BuildPartida({
  participante: p,
  nivel,
  cargar,
}: {
  participante: Participante
  nivel: 2 | 3
  /** Para tests: reemplaza la descarga de las habilidades del campeón. */
  cargar?: CargarHabilidades
}) {
  const { t } = useIdioma()
  const id = useId()
  const build = revisarBuild(p.build)
  const runasPrincipales = build?.runasPrincipales ?? (p.runaPrincipal != null ? [p.runaPrincipal] : [])
  const faltanRunas = build !== null && (build.runasPrincipales === null || build.runasSecundarias === null || build.fragmentos === null)
  const estiloPrincipal = build?.estiloPrincipal ?? null
  const runasSecundarias = build?.runasSecundarias ?? []
  const estiloSecundario = p.estiloSecundario ?? null
  const fragmentos = build?.fragmentos ?? []
  const sinRunas = runasPrincipales.length + runasSecundarias.length + fragmentos.length === 0 && estiloPrincipal === null && estiloSecundario === null

  return (
    <Tarjeta className="jugador build" role={nivel === 3 ? 'group' : undefined} aria-labelledby={`${id}-jugador`}>
      <QuienJugador participante={p} id={`${id}-jugador`} nivel={nivel} />
      {!build && <p className="aviso">{t('build.faltanDatos')}</p>}

      <div className="build__final">
        <Seccion titulo={t('build.items')} nivel={nivel}>
          <div className="build__iconos">
            {Array.from({ length: SLOTS }, (_, slot) => (
              <IconoRecurso key={slot} tipo="items" id={p.items?.[slot] ?? null} tamano={32} />
            ))}
          </div>
        </Seccion>
        <Seccion titulo={t('build.hechizos')} nivel={nivel}>
          <div className="build__iconos">
            <IconoRecurso tipo="hechizos" id={p.hechizo1} tamano={32} />
            <IconoRecurso tipo="hechizos" id={p.hechizo2} tamano={32} />
          </div>
        </Seccion>
      </div>

      <Seccion titulo={t('build.runas')} nivel={nivel}>
        {sinRunas ? (
          <p className="detalle__ayuda">{t('build.sinRunas')}</p>
        ) : (
          <div className="build__runas">
            <Arbol titulo={t('build.principal')} estilo={estiloPrincipal} runas={runasPrincipales} secundaria={false} />
            <Arbol titulo={t('build.secundaria')} estilo={estiloSecundario} runas={runasSecundarias} secundaria />
            {fragmentos.length > 0 && <Fragmentos fragmentos={fragmentos} />}
          </div>
        )}
        {!sinRunas && faltanRunas && <p className="detalle__ayuda">{t('build.runasIncompletas')}</p>}
      </Seccion>

      {build && (
        <>
          <Seccion titulo={t('build.compras')} nivel={nivel}>
            <Compras compras={build.compras} />
          </Seccion>
          <Seccion titulo={t('build.habilidades')} nivel={nivel}>
            <Habilidades habilidades={build.habilidades} campeonId={p.campeonId} cargar={cargar} />
          </Seccion>
        </>
      )}
    </Tarjeta>
  )
}

function Seccion({ titulo, nivel, children }: { titulo: string; nivel: 2 | 3; children: ReactNode }) {
  const Subtitulo = nivel === 2 ? 'h3' : 'h4'
  return (
    <div className="build__seccion">
      <Subtitulo className="jugador__subtitulo">{titulo}</Subtitulo>
      {children}
    </div>
  )
}

function Compras({ compras }: { compras: readonly EventoItem[] | null }) {
  const { t } = useIdioma()
  if (!compras?.length) return <p className="detalle__ayuda">{t(compras ? 'build.ningunaCompra' : 'build.sinCompras')}</p>
  return (
    <ol className="build__compras">
      {comprasPorMinuto(compras).map(({ minuto, eventos }) => (
        <li key={minuto} className="build__minuto">
          <span className="build__etiqueta">{t('build.minuto').replace('{minuto}', String(minuto))}</span>
          <ul className="build__iconos">
            {eventos.map((e, i) => (
              <li key={i} className={e.venta ? 'build__evento build__evento--venta' : 'build__evento'}>
                <IconoRecurso tipo="items" id={e.itemId} tamano={32} />
                {e.venta && <span className="build__venta">{t('build.venta')}</span>}
              </li>
            ))}
          </ul>
        </li>
      ))}
    </ol>
  )
}

function Habilidades({ habilidades, campeonId, cargar }: { habilidades: readonly (number | null)[] | null; campeonId: number; cargar?: CargarHabilidades }) {
  const { t } = useIdioma()
  const iconos = useHabilidadesCampeon(campeonId, cargar)
  if (!habilidades?.length) return <p className="detalle__ayuda">{t(habilidades ? 'build.ningunaHabilidad' : 'build.sinHabilidades')}</p>
  return <TablaHabilidades habilidades={habilidades} iconos={iconos} etiqueta={t('build.habilidadesAyuda')} />
}
