import { useState, type ReactNode } from 'react'
import { claveFragmento, filasDeArbol, filasDeFragmentos, urlFragmento, type Opcion } from '../build'
import { useIdioma } from '../i18n/idioma'
import { IconoRecurso, RecursoConNombre, useRecursos } from './Recursos'

/*
 * Runas como en el cliente (KAN-82), compartidas entre la build de una Partida y la página del
 * campeón (KAN-110).
 */

/** Una rama: encabezado con el estilo y el árbol como en el cliente; sin árbol disponible, las runas elegidas en lista. */
export function Arbol({ titulo, estilo, runas, secundaria }: { titulo: string; estilo: number | null; runas: readonly number[]; secundaria: boolean }) {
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
export function Fragmentos({ fragmentos }: { fragmentos: readonly number[] }) {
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
