import { useId, type ReactNode } from 'react'
import type { Bloque, Camino, Cores, EstadisticasCampeon, Habilidades, Hechizos, ItemsElegidos, OpcionesPosicion, Posicion, Runas } from '../api/campeones'
import { HABILIDADES } from '../build'
import { formatoNumero } from '../formato'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { Arbol, Fragmentos } from './Arboles'
import { MuestraChica, useTextoPartidas, Winrate } from './CifrasCampeon'
import { IconoRecurso } from './Recursos'
import { EncabezadoHabilidad, TablaHabilidades, useHabilidadesCampeon } from './TablaHabilidades'

/*
 * Bloques de la página del campeón (KAN-110). Cada uno muestra la opción más usada con su winrate y
 * cantidad (los cores, hasta tres: KAN-117); sin partidas y no disponible son estados distintos, sin porcentajes ni íconos de relleno.
 */

const TITULO_POSICION: Record<Posicion, Clave> = { 4: 'campeon.objeto4', 5: 'campeon.objeto5', 6: 'campeon.objeto6' }

export function BloquesCampeon({ datos, campeonId }: { datos: EstadisticasCampeon; campeonId: number }) {
  const { t } = useIdioma()
  return (
    <div className="ficha-campeon__bloques">
      <Panel titulo={t('build.runas')} variante="runas" resumen={<Resumen bloque={datos.runas} />}>
        <Contenido bloque={datos.runas}>{(runas) => <ContenidoRunas runas={runas} />}</Contenido>
      </Panel>
      <Panel titulo={t('build.hechizos')} variante="hechizos" resumen={<Resumen bloque={datos.hechizos} />}>
        <Contenido bloque={datos.hechizos}>{(hechizos) => <ContenidoHechizos hechizos={hechizos} />}</Contenido>
      </Panel>
      <Panel titulo={t('campeon.objetos')} variante="objetos">
        <div className="ficha-objetos">
          <Seccion titulo={t('campeon.iniciales')}>
            <Contenido bloque={datos.iniciales}>{(iniciales) => <Iniciales {...iniciales} />}</Contenido>
            <Resumen bloque={datos.iniciales} />
          </Seccion>
          <Seccion titulo={t('campeon.core')}>
            <ListaCores cores={datos.cores} caminos={datos.caminos} />
          </Seccion>
          <Opciones opciones={datos.opciones} />
        </div>
      </Panel>
      <Panel titulo={t('campeon.habilidades')} variante="habilidades" resumen={<Resumen bloque={datos.habilidades} />}>
        <Contenido bloque={datos.habilidades}>
          {(habilidades) => <ContenidoHabilidades habilidades={habilidades} campeonId={campeonId} />}
        </Contenido>
      </Panel>
    </div>
  )
}

function Panel({ titulo, variante, resumen, children }: { titulo: string; variante: string; resumen?: ReactNode; children: ReactNode }) {
  const id = useId()
  return (
    <section className={`ficha-panel ficha-panel--${variante}`} aria-labelledby={id}>
      <div className="ficha-panel__cabecera">
        <h2 id={id} className="ficha-panel__titulo">
          {titulo}
        </h2>
        {resumen}
      </div>
      {children}
    </section>
  )
}

function Seccion({ titulo, variante, children }: { titulo: string; variante?: 'ancha' | 'prioridad' | 'niveles'; children: ReactNode }) {
  return (
    <div className={variante ? `ficha-seccion ficha-seccion--${variante}` : 'ficha-seccion'}>
      <h3 className="ficha-seccion__titulo">{titulo}</h3>
      {children}
    </div>
  )
}

const SinPartidas = () => <p className="ficha-vacio">{useIdioma().t('campeon.sinPartidas')}</p>
const NoDisponible = () => <p className="ficha-vacio ficha-vacio--no-disponible">{useIdioma().t('campeon.noDisponible')}</p>

/** Estado del bloque: no disponible, sin partidas o su contenido. */
function Contenido<C>({ bloque, children }: { bloque: Bloque<C> | null; children: (contenido: C) => ReactNode }) {
  if (!bloque) return <NoDisponible />
  if (bloque.partidas === 0 || bloque.contenido === null) return <SinPartidas />
  return children(bloque.contenido)
}

/** Winrate y cantidad de la opción mostrada; nada si el bloque no tiene datos. */
function Resumen({ bloque }: { bloque: Bloque<unknown> | null }) {
  const { t, idioma } = useIdioma()
  if (!bloque || bloque.partidas === 0 || bloque.winrate === null) return null
  const { partidas, partidasConDato, winrate } = bloque
  const total = t(partidasConDato === 1 ? 'campeon.deTotalUna' : 'campeon.deTotal')
    .replace('{partidas}', formatoNumero(partidas, idioma))
    .replace('{total}', formatoNumero(partidasConDato, idioma))
  return (
    <p className="ficha-resumen">
      <Winrate valor={winrate} className="ficha-resumen__winrate" />
      <span className="ficha-resumen__etiqueta">{t('campeon.deVictorias')}</span>
      <span className="ficha-resumen__total">{total}</span>
      <MuestraChica partidas={partidas} />
    </p>
  )
}

/** Color de cada rama, como en el cliente; una rama desconocida usa el acento. */
const TONO_RAMA: Record<number, string> = { 8000: 'precision', 8100: 'dominacion', 8200: 'brujeria', 8300: 'inspiracion', 8400: 'valor' }
const claseRama = (estilo: number) => ['ficha-rama', TONO_RAMA[estilo] && `ficha-rama--${TONO_RAMA[estilo]}`].filter(Boolean).join(' ')

function ContenidoRunas({ runas }: { runas: Runas }) {
  const { t } = useIdioma()
  return (
    <div className="ficha-runas">
      <div className={claseRama(runas.estiloPrincipal)}>
        <Arbol titulo={t('build.principal')} estilo={runas.estiloPrincipal} runas={runas.principales} secundaria={false} />
      </div>
      <div className={claseRama(runas.estiloSecundario)}>
        <Arbol titulo={t('build.secundaria')} estilo={runas.estiloSecundario} runas={runas.secundarias} secundaria />
      </div>
      <div className="ficha-rama ficha-rama--fragmentos">
        <Fragmentos fragmentos={runas.fragmentos} />
      </div>
    </div>
  )
}

function ContenidoHechizos({ hechizos }: { hechizos: Hechizos }) {
  return (
    <ul className="ficha-hechizos">
      {[hechizos.hechizo1, hechizos.hechizo2].map((id, i) => (
        <li key={i}>
          <IconoRecurso tipo="hechizos" id={id} tamano={40} />
        </li>
      ))}
    </ul>
  )
}

function ContenidoHabilidades({ habilidades, campeonId }: { habilidades: Habilidades; campeonId: number }) {
  const { t } = useIdioma()
  const iconos = useHabilidadesCampeon(campeonId)
  return (
    <>
      <Seccion titulo={t('campeon.prioridad')} variante="prioridad">
        <ol className="ficha-prioridad">
          {habilidades.prioridad.map((h, i) => (
            <li key={h} className="ficha-prioridad__paso">
              {i > 0 && (
                <span className="ficha-prioridad__signo" aria-hidden="true">
                  &gt;
                </span>
              )}
              <EncabezadoHabilidad letra={HABILIDADES[h - 1]} habilidad={iconos?.[h - 1] ?? null} />
            </li>
          ))}
        </ol>
      </Seccion>
      <Seccion titulo={t('campeon.nivelPorNivel')} variante="niveles">
        <TablaHabilidades habilidades={habilidades.niveles} iconos={iconos} etiqueta={t('campeon.habilidadesAyuda')} />
      </Seccion>
    </>
  )
}

/** Los objetos iniciales, con los repetidos agrupados. */
function Iniciales({ items }: ItemsElegidos) {
  const cantidades = new Map<number, number>()
  for (const item of items) cantidades.set(item, (cantidades.get(item) ?? 0) + 1)
  return (
    <ul className="ficha-objetos__lista">
      {[...cantidades].map(([item, cantidad]) => (
        <li key={item} className="ficha-objetos__item">
          <IconoRecurso tipo="items" id={item} tamano={40} />
          {cantidad > 1 && <span className="ficha-objetos__cantidad">×{cantidad}</span>}
        </li>
      ))}
    </ul>
  )
}

/** Del más jugado al menos: sus objetos con las cifras al lado y, debajo, cómo se arma cada uno. */
function ListaCores({ cores, caminos }: { cores: Cores | null; caminos: ReadonlyMap<number, Camino> }) {
  const { t } = useIdioma()
  if (!cores) return <NoDisponible />
  if (cores.opciones.length === 0) return <SinPartidas />
  return (
    <>
      <p className="ficha-cores__ayuda">{t('campeon.caminosAyuda')}</p>
      <ol className="ficha-cores">
        {cores.opciones.map((opcion) => (
          <li key={opcion.contenido?.items.join('-')} className="ficha-cores__core">
            {opcion.contenido && <Core {...opcion.contenido} />}
            <Resumen bloque={opcion} />
            <ul className="ficha-caminos" aria-label={t('campeon.caminos')}>
              {opcion.contenido?.items.map((item, i) => (
                <li key={i} className="ficha-caminos__camino">
                  <CaminoDeItem item={item} camino={caminos.get(item)} />
                </li>
              ))}
            </ul>
          </li>
        ))}
      </ol>
    </>
  )
}

/** Los componentes en orden de compra y, al final, el objeto que arman (KAN-118). */
function CaminoDeItem({ item, camino }: { item: number; camino: Camino | undefined }) {
  const { t, idioma } = useIdioma()
  return (
    <>
      <span className="ficha-caminos__pasos">
        {camino?.componentes.map((componente, i) => (
          <span key={i} className="ficha-caminos__paso">
            <IconoRecurso tipo="items" id={componente} tamano={28} />
            <span className="ficha-objetos__flecha" aria-hidden="true">
              →
            </span>
          </span>
        ))}
        <IconoRecurso tipo="items" id={item} tamano={28} />
        {camino?.componentes.length === 0 && <span className="ficha-caminos__una-vez">{t('campeon.deUnaVez')}</span>}
        {!camino && <span className="ficha-caminos__cifras">{t('campeon.caminoNoDisponible')}</span>}
      </span>
      {camino && (
        <span className="ficha-caminos__cifras">
          {t(camino.partidasConDato === 1 ? 'campeon.deTotalUna' : 'campeon.deTotal')
            .replace('{partidas}', formatoNumero(camino.partidas, idioma))
            .replace('{total}', formatoNumero(camino.partidasConDato, idioma))}
          <MuestraChica partidas={camino.partidas} />
        </span>
      )}
    </>
  )
}

function Core({ items }: ItemsElegidos) {
  return (
    <ol className="ficha-objetos__lista">
      {items.map((item, i) => (
        <li key={i} className="ficha-objetos__item">
          {i > 0 && (
            <span className="ficha-objetos__flecha" aria-hidden="true">
              →
            </span>
          )}
          <IconoRecurso tipo="items" id={item} tamano={40} />
        </li>
      ))}
    </ol>
  )
}

function Opciones({ opciones }: { opciones: OpcionesPosicion[] | null }) {
  const { t } = useIdioma()
  const textoPartidas = useTextoPartidas()
  // No disponibles las tres: un solo aviso en lugar de repetirlo por posición.
  if (!opciones) {
    return (
      <Seccion variante="ancha" titulo={[4, 5, 6].map((p) => t(TITULO_POSICION[p as Posicion])).join(' · ')}>
        <NoDisponible />
      </Seccion>
    )
  }
  return (
    <>
      {opciones.map(({ posicion, datos }) => (
        <Seccion key={posicion} titulo={t(TITULO_POSICION[posicion])}>
          {!datos ? (
            <NoDisponible />
          ) : datos.partidasConDato === 0 ? (
            <SinPartidas />
          ) : datos.items.length === 0 ? (
            // Hubo partidas, pero todo lo comprado en esa posición ya está en los tres primeros.
            <p className="ficha-vacio">{t('campeon.sinOpciones')}</p>
          ) : (
            <ul className="ficha-opciones__lista">
              {datos.items.map((o) => (
                <li key={o.item} className="ficha-opciones__opcion">
                  <IconoRecurso tipo="items" id={o.item} tamano={40} />
                  <span className="ficha-opciones__cifras">
                    <Winrate valor={o.winrate} className="ficha-opciones__winrate" />
                    <span className="ficha-opciones__partidas">{textoPartidas(o.partidas)}</span>
                    <MuestraChica partidas={o.partidas} />
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Seccion>
      ))}
    </>
  )
}
