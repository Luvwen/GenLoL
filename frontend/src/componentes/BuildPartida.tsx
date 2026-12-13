import { useId, type ReactNode } from 'react'
import type { EventoItem, Participante } from '../api/partidas'
import { claveFragmento, comprasPorMinuto, HABILIDADES, nivelesDeGrilla, revisarBuild } from '../build'
import { useIdioma } from '../i18n/idioma'
import { QuienJugador } from './QuienJugador'
import { IconoRecurso, RecursoConNombre } from './Recursos'
import { Tarjeta } from './Tarjeta'

const SLOTS = 7

/**
 * Build de un Participante (KAN-70): ítems finales, hechizos, runas, compras por minuto y habilidades
 * por nivel. Sin `build` (Partida anterior a KAN-69) se ve lo ya guardado y un aviso.
 */
export function BuildPartida({ participante: p, nivel }: { participante: Participante; nivel: 2 | 3 }) {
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
            <Arbol titulo={t('build.principal')} estilo={estiloPrincipal} runas={runasPrincipales} />
            <Arbol titulo={t('build.secundaria')} estilo={estiloSecundario} runas={runasSecundarias} />
            {fragmentos.length > 0 && (
              <div className="build__arbol">
                <p className="build__etiqueta">{t('build.fragmentos')}</p>
                <ul className="build__lista">
                  {fragmentos.map((f, i) => (
                    <li key={i}>{t(claveFragmento(f)).replace('{id}', String(f))}</li>
                  ))}
                </ul>
              </div>
            )}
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
            <Habilidades habilidades={build.habilidades} />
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

function Arbol({ titulo, estilo, runas }: { titulo: string; estilo: number | null; runas: readonly number[] }) {
  if (estilo === null && runas.length === 0) return null
  return (
    <div className="build__arbol">
      <p className="build__etiqueta">{titulo}</p>
      {estilo !== null && (
        <p className="build__estilo">
          <RecursoConNombre tipo="runas" id={estilo} />
        </p>
      )}
      {runas.length > 0 && (
        <ul className="build__lista">
          {runas.map((r, i) => (
            <li key={i}>
              <RecursoConNombre tipo="runas" id={r} />
            </li>
          ))}
        </ul>
      )}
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

function Habilidades({ habilidades }: { habilidades: readonly number[] | null }) {
  const { t } = useIdioma()
  if (!habilidades?.length) return <p className="detalle__ayuda">{t(habilidades ? 'build.ningunaHabilidad' : 'build.sinHabilidades')}</p>
  const niveles = nivelesDeGrilla(habilidades)
  return (
    // Con foco propio: en móvil la grilla se desplaza también con las flechas del teclado.
    <div className="build__grilla" role="group" aria-label={t('build.habilidadesAyuda')} tabIndex={0}>
      <table className="habilidades">
        <thead>
          <tr>
            <th scope="col">
              <span className="solo-lector">{t('build.habilidad')}</span>
            </th>
            {niveles.map((n) => (
              <th key={n} scope="col">
                <span className="solo-lector">{t('partida.nivel')} </span>
                {n}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {HABILIDADES.map((letra, i) => (
            <tr key={letra} className={letra === 'R' ? 'habilidades__definitiva' : undefined}>
              <th scope="row">{letra}</th>
              {niveles.map((n) =>
                habilidades[n - 1] === i + 1 ? (
                  <td key={n} className="habilidades__subida">
                    {n}
                  </td>
                ) : (
                  <td key={n} />
                ),
              )}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
