import { useId, type ReactNode } from 'react'
import type { Bloque, EstadisticasCampeon, Habilidades, Hechizos, ItemsElegidos, OpcionesPosicion, Posicion, Runas } from '../api/campeones'
import { HABILIDADES } from '../build'
import { formatoNumero } from '../formato'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { Arbol, Fragmentos } from './Arboles'
import { MuestraChica, useTextoPartidas, Winrate } from './CifrasCampeon'
import { IconoRecurso, RecursoConNombre } from './Recursos'
import { EncabezadoHabilidad, TablaHabilidades, useHabilidadesCampeon } from './TablaHabilidades'
import { Tarjeta } from './Tarjeta'

/*
 * Bloques de la página del campeón (KAN-110). Cada uno muestra la opción más usada con su winrate y
 * cantidad; sin partidas y no disponible son estados distintos, sin porcentajes ni íconos de relleno.
 */

const TITULO_POSICION: Record<Posicion, Clave> = { 4: 'campeon.objeto4', 5: 'campeon.objeto5', 6: 'campeon.objeto6' }

export function BloquesCampeon({ datos, campeonId }: { datos: EstadisticasCampeon; campeonId: number }) {
  const { t } = useIdioma()
  return (
    <div className="ficha-campeon__bloques">
      <Panel titulo={t('build.runas')} variante="runas">
        <Contenido bloque={datos.runas}>{(runas) => <ContenidoRunas runas={runas} />}</Contenido>
      </Panel>
      <Panel titulo={t('build.hechizos')} variante="hechizos">
        <Contenido bloque={datos.hechizos}>{(hechizos) => <ContenidoHechizos hechizos={hechizos} />}</Contenido>
      </Panel>
      <Panel titulo={t('campeon.habilidades')} variante="habilidades">
        <Contenido bloque={datos.habilidades}>
          {(habilidades) => <ContenidoHabilidades habilidades={habilidades} campeonId={campeonId} />}
        </Contenido>
      </Panel>
      <Panel titulo={t('campeon.objetos')} variante="objetos">
        <div className="ficha-objetos__fijos">
          <Seccion titulo={t('campeon.iniciales')}>
            <Contenido bloque={datos.iniciales}>{(iniciales) => <Iniciales {...iniciales} />}</Contenido>
          </Seccion>
          <Seccion titulo={t('campeon.core')}>
            <Contenido bloque={datos.core}>{(core) => <Core {...core} />}</Contenido>
          </Seccion>
        </div>
        <Opciones opciones={datos.opciones} />
      </Panel>
    </div>
  )
}

function Panel({ titulo, variante, children }: { titulo: string; variante: string; children: ReactNode }) {
  const id = useId()
  return (
    <Tarjeta className={`ficha-panel ficha-panel--${variante}`} aria-labelledby={id}>
      <h2 id={id} className="ficha-panel__titulo">
        {titulo}
      </h2>
      {children}
    </Tarjeta>
  )
}

function Seccion({ titulo, children }: { titulo: string; children: ReactNode }) {
  return (
    <div className="ficha-seccion">
      <h3 className="ficha-seccion__titulo">{titulo}</h3>
      {children}
    </div>
  )
}

const SinPartidas = () => <p className="ficha-vacio">{useIdioma().t('campeon.sinPartidas')}</p>
const NoDisponible = () => <p className="ficha-vacio ficha-vacio--no-disponible">{useIdioma().t('campeon.noDisponible')}</p>

/** Estado del bloque: no disponible, sin partidas, o el resumen de la opción y su contenido. */
function Contenido<C>({ bloque, children }: { bloque: Bloque<C> | null; children: (contenido: C) => ReactNode }) {
  const { t, idioma } = useIdioma()
  if (!bloque) return <NoDisponible />
  const { partidas, partidasConDato, winrate, contenido } = bloque
  if (partidas === 0 || winrate === null || contenido === null) return <SinPartidas />
  const total = t(partidasConDato === 1 ? 'campeon.deTotalUna' : 'campeon.deTotal')
    .replace('{partidas}', formatoNumero(partidas, idioma))
    .replace('{total}', formatoNumero(partidasConDato, idioma))
  return (
    <>
      <p className="ficha-resumen">
        <Winrate valor={winrate} className="ficha-resumen__winrate" />
        <span className="ficha-resumen__etiqueta">{t('campeon.deVictorias')}</span>
        <span className="ficha-resumen__total">{total}</span>
        <MuestraChica partidas={partidas} />
      </p>
      {children(contenido)}
    </>
  )
}

function ContenidoRunas({ runas }: { runas: Runas }) {
  const { t } = useIdioma()
  return (
    <div className="build__runas">
      <Arbol titulo={t('build.principal')} estilo={runas.estiloPrincipal} runas={runas.principales} secundaria={false} />
      <Arbol titulo={t('build.secundaria')} estilo={runas.estiloSecundario} runas={runas.secundarias} secundaria />
      <Fragmentos fragmentos={runas.fragmentos} />
    </div>
  )
}

function ContenidoHechizos({ hechizos }: { hechizos: Hechizos }) {
  return (
    <ul className="ficha-hechizos">
      {[hechizos.hechizo1, hechizos.hechizo2].map((id, i) => (
        <li key={i}>
          <RecursoConNombre tipo="hechizos" id={id} tamano={32} />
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
      <Seccion titulo={t('campeon.prioridad')}>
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
      <Seccion titulo={t('campeon.nivelPorNivel')}>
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
          <IconoRecurso tipo="items" id={item} tamano={32} />
          {cantidad > 1 && <span className="ficha-objetos__cantidad">×{cantidad}</span>}
        </li>
      ))}
    </ul>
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
          <IconoRecurso tipo="items" id={item} tamano={32} />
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
      <Seccion titulo={[4, 5, 6].map((p) => t(TITULO_POSICION[p as Posicion])).join(' · ')}>
        <NoDisponible />
      </Seccion>
    )
  }
  return (
    <div className="ficha-opciones">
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
                  <IconoRecurso tipo="items" id={o.item} tamano={32} />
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
    </div>
  )
}
