import { useEffect, useState } from 'react'
import { cargarHabilidades, type HabilidadesCampeon, type Recurso } from '../api/dataDragon'
import { HABILIDADES, nivelesDeGrilla } from '../build'
import { useIdioma, type Idioma } from '../i18n/idioma'

/*
 * Grilla de habilidades por nivel (KAN-70 y KAN-83), compartida entre la build de una Partida y la
 * página del campeón (KAN-110).
 */

export type CargarHabilidades = (idioma: Idioma, campeonId: number) => Promise<HabilidadesCampeon>

/** Habilidades del campeón en el idioma activo (KAN-83); null mientras cargan o si falló la descarga. */
export function useHabilidadesCampeon(campeonId: number, cargar: CargarHabilidades = cargarHabilidades): HabilidadesCampeon | null {
  const { idioma } = useIdioma()
  const [estado, setEstado] = useState<{ clave: string; habilidades: HabilidadesCampeon } | null>(null)
  const clave = `${idioma}:${campeonId}`

  useEffect(() => {
    let vigente = true
    cargar(idioma, campeonId).then(
      (habilidades) => {
        if (vigente) setEstado({ clave: `${idioma}:${campeonId}`, habilidades })
      },
      () => {
        // Data Dragon caído o campeón desconocido: quedan las letras.
      },
    )
    return () => {
      vigente = false
    }
  }, [idioma, campeonId, cargar])

  return estado?.clave === clave ? estado.habilidades : null
}

/** La habilidad (1=Q … 4=R) subida en cada nivel; null deja la columna sin marcar. */
export function TablaHabilidades({
  habilidades,
  iconos,
  etiqueta,
}: {
  habilidades: readonly (number | null)[]
  iconos: HabilidadesCampeon | null
  /** Nombre accesible de la grilla. */
  etiqueta: string
}) {
  const { t } = useIdioma()
  const niveles = nivelesDeGrilla(habilidades)
  return (
    // Con foco propio: en móvil la grilla se desplaza también con las flechas del teclado.
    <div className="build__grilla" role="group" aria-label={etiqueta} tabIndex={0}>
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
              <th scope="row">
                <EncabezadoHabilidad letra={letra} habilidad={iconos?.[i] ?? null} />
              </th>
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

/** Ícono de la habilidad con su letra encima; sin ícono (cargando, falla o imagen rota), solo la letra. */
export function EncabezadoHabilidad({ letra, habilidad }: { letra: string; habilidad: Recurso | null }) {
  const [rota, setRota] = useState<string | null>(null)
  if (!habilidad || rota === habilidad.imagen) return <>{letra}</>
  return (
    // La letra va primero en el DOM: el encabezado de fila se lee "Q Orbe del engaño".
    <span className="habilidades__habilidad" title={habilidad.nombre}>
      <span className="habilidades__letra">{letra}</span>{' '}
      <img
        className="habilidades__icono"
        src={habilidad.imagen}
        alt={habilidad.nombre}
        width={24}
        height={24}
        loading="lazy"
        referrerPolicy="no-referrer"
        onError={() => setRota(habilidad.imagen)}
      />
    </span>
  )
}
