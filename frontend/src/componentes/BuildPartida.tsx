import { useId, useState, type ReactNode } from 'react'
import type { EventoItem, Participante } from '../api/partidas'
import { claveFragmento, comprasPorMinuto, filasDeArbol, filasDeFragmentos, HABILIDADES, nivelesDeGrilla, revisarBuild, urlFragmento, type Opcion } from '../build'
import { useIdioma } from '../i18n/idioma'
import { QuienJugador } from './QuienJugador'
import { IconoRecurso, RecursoConNombre, useRecursos } from './Recursos'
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

/** Una rama: encabezado con el estilo y el árbol como en el cliente; sin árbol disponible, las runas elegidas en lista. */
function Arbol({ titulo, estilo, runas, secundaria }: { titulo: string; estilo: number | null; runas: readonly number[]; secundaria: boolean }) {
  const recursos = useRecursos()
  if (estilo === null && runas.length === 0) return null
  const filas = filasDeArbol(recursos?.arboles, estilo, runas, secundaria)
  return (
    <div className="build__arbol">
      <p className="build__etiqueta">{titulo}</p>
      {estilo !== null && (
        <p className="build__estilo">
          <RecursoConNombre tipo="runas" id={estilo} />
        </p>
      )}
      {filas ? (
        <div className="build__filas">
          {filas.map((fila, i) => (
            <ul key={i} className={!secundaria && i === 0 ? 'build__fila build__fila--clave' : 'build__fila'}>
              {fila.map((o) => (
                <OpcionArbol key={o.id} opcion={o}>
                  <IconoRecurso tipo="runas" id={o.id} tamano={!secundaria && i === 0 ? 36 : 28} />
                </OpcionArbol>
              ))}
            </ul>
          ))}
        </div>
      ) : (
        runas.length > 0 && (
          <ul className="build__lista">
            {runas.map((r, i) => (
              <li key={i}>
                <RecursoConNombre tipo="runas" id={r} />
              </li>
            ))}
          </ul>
        )
      )}
    </div>
  )
}

/** Elegida a color y con nombre; el resto atenuada y fuera del árbol de accesibilidad. */
function OpcionArbol({ opcion, children }: { opcion: Opcion; children: ReactNode }) {
  return opcion.elegida ? (
    <li className="build__opcion">{children}</li>
  ) : (
    <li className="build__opcion build__opcion--apagada" aria-hidden="true">
      {children}
    </li>
  )
}

/** Tres filas de fragmentos con su ícono; los íconos son una lista cerrada del código. */
function Fragmentos({ fragmentos }: { fragmentos: readonly number[] }) {
  const { t } = useIdioma()
  return (
    <div className="build__arbol">
      <p className="build__etiqueta">{t('build.fragmentos')}</p>
      <div className="build__filas">
        {filasDeFragmentos(fragmentos).map((fila, i) => (
          <ul key={i} className="build__fila">
            {fila.map((o) => (
              <OpcionArbol key={o.id} opcion={o}>
                <IconoFragmento id={o.id} />
              </OpcionArbol>
            ))}
          </ul>
        ))}
      </div>
    </div>
  )
}

function IconoFragmento({ id }: { id: number }) {
  const { t } = useIdioma()
  const [rota, setRota] = useState(false)
  const url = urlFragmento(id)
  const nombre = t(claveFragmento(id)).replace('{id}', String(id))
  if (!url || rota) return <span className="icono icono--22 icono--marcador" role="img" aria-label={nombre} title={nombre} data-testid="icono-marcador" />
  return (
    <img
      className="icono icono--22"
      src={url}
      alt={nombre}
      title={nombre}
      width={22}
      height={22}
      loading="lazy"
      referrerPolicy="no-referrer"
      onError={() => setRota(true)}
    />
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
