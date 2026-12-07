import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import {
  COLAS_RANGO,
  DIAS_LP,
  obtenerResumen,
  obtenerSerieLp,
  type ColaRango,
  type CompaneroFrecuente,
  type Perfil,
  type PuntoLp,
  type Resumen,
  type ResumenCampeon,
} from '../api/perfiles'
import { formatoNota, formatoNumero, formatoPorcentaje } from '../formato'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import type { CodigoRegion } from '../regiones'
import type { RiotId } from '../riotId'
import { rutaPerfil, rutaPersonaje } from '../rutas'
import { Campeon } from './Campeon'
import { Cargando, ErrorEstado } from './Estados'
import { GraficoLp } from './GraficoLp'
import { InsigniaRango } from './InsigniaRango'

const NOMBRE_COLA: Record<ColaRango, Clave> = { 420: 'cola.soloDuo', 440: 'cola.flex' }
/** Filas de campeones visibles en la columna: el resto queda para la pestaña de campeones. */
const CAMPEONES_VISIBLES = 7

type Props = {
  perfil: Perfil
  region: CodigoRegion
  riotId: RiotId
  /** Cambia con cada Actualización: vuelve a pedir el gráfico y los resúmenes. */
  recarga: number
}

/** Columna lateral del Perfil (KAN-42): rango por cola, gráfico de LP, campeones y "jugaste con". */
export function ColumnaLateral({ perfil, region, riotId, recarga }: Props) {
  const { t } = useIdioma()
  const [cola, setCola] = useState<ColaRango>(420)
  const serie = useConsulta((signal) => obtenerSerieLp(region, riotId, cola, signal), [region, riotId, cola, recarga])
  const resumen = useConsulta((signal) => obtenerResumen(region, riotId, cola, signal), [region, riotId, cola, recarga])

  return (
    <aside className="lateral" aria-label={t('lateral.titulo')}>
      <RangosPorCola perfil={perfil} />

      <div className="lateral__selector" role="group" aria-label={t('lateral.cola')}>
        {COLAS_RANGO.map((opcion) => (
          <button
            key={opcion}
            type="button"
            className="lateral__opcion"
            aria-pressed={cola === opcion}
            onClick={() => setCola(opcion)}
          >
            {t(NOMBRE_COLA[opcion])}
          </button>
        ))}
      </div>

      <section className="tarjeta lateral__bloque" aria-labelledby="lateral-lp">
        <h2 id="lateral-lp" className="lateral__titulo">
          {t('lp.titulo').replace('{cola}', t(NOMBRE_COLA[cola])).replace('{dias}', String(DIAS_LP))}
        </h2>
        <Estado consulta={serie}>{(datos: PuntoLp[]) => <GraficoLp serie={datos} />}</Estado>
      </section>

      <section className="tarjeta lateral__bloque" aria-labelledby="lateral-campeones">
        <h2 id="lateral-campeones" className="lateral__titulo">
          {t('campeones.titulo')}
        </h2>
        <Estado consulta={resumen}>
          {(datos: Resumen) => <ResumenCampeones campeones={datos?.campeones} region={region} riotId={riotId} />}
        </Estado>
      </section>

      <section className="tarjeta lateral__bloque" aria-labelledby="lateral-companeros">
        <h2 id="lateral-companeros" className="lateral__titulo">
          {t('jugasteCon.titulo')}
        </h2>
        <Estado consulta={resumen}>
          {(datos: Resumen) => <JugasteCon companeros={datos?.jugasteCon} region={region} />}
        </Estado>
      </section>
    </aside>
  )
}

type Consulta<T> = { tipo: 'cargando' } | { tipo: 'error'; reintentar: () => void } | { tipo: 'listo'; datos: T }

/** Pide al montar y cuando cambian las dependencias; un pedido viejo nunca pisa a uno nuevo. */
function useConsulta<T>(pedir: (signal: AbortSignal) => Promise<T>, dependencias: unknown[]): Consulta<T> {
  const [reintento, setReintento] = useState(0)
  const clave = JSON.stringify([...dependencias, reintento])
  const [estado, setEstado] = useState<{ clave: string; resultado: { ok: true; datos: T } | { ok: false } } | null>(null)
  // pedir se arma en cada render: se guarda la última y la clave decide cuándo volver a pedir.
  const ultimoPedir = useRef(pedir)
  useEffect(() => {
    ultimoPedir.current = pedir
  })

  useEffect(() => {
    const controller = new AbortController()
    ultimoPedir.current(controller.signal).then(
      (datos) => setEstado({ clave, resultado: { ok: true, datos } }),
      () => {
        if (!controller.signal.aborted) setEstado({ clave, resultado: { ok: false } })
      },
    )
    return () => controller.abort()
  }, [clave])

  if (!estado || estado.clave !== clave) return { tipo: 'cargando' }
  if (!estado.resultado.ok) return { tipo: 'error', reintentar: () => setReintento((n) => n + 1) }
  return { tipo: 'listo', datos: estado.resultado.datos }
}

function Estado<T>({ consulta, children }: { consulta: Consulta<T>; children: (datos: T) => ReactNode }) {
  if (consulta.tipo === 'cargando') return <Cargando />
  if (consulta.tipo === 'error') return <ErrorEstado onReintentar={consulta.reintentar} />
  return <>{children(consulta.datos)}</>
}

const numero = (v: unknown): number | null => (typeof v === 'number' && Number.isFinite(v) ? v : null)

/** Rango actual de cada cola con tier, LP, V-D y WR. */
export function RangosPorCola({ perfil }: { perfil: Perfil }) {
  const { t, idioma } = useIdioma()
  return (
    <section className="tarjeta lateral__bloque" aria-labelledby="lateral-rangos">
      <h2 id="lateral-rangos" className="lateral__titulo">
        {t('lateral.rangos')}
      </h2>
      <dl className="rangos-cola">
        {COLAS_RANGO.map((cola) => {
          const rango = Array.isArray(perfil.rangos) ? perfil.rangos.find((r) => r?.cola?.id === cola) : undefined
          const victorias = numero(rango?.victorias)
          const derrotas = numero(rango?.derrotas)
          const total = victorias !== null && derrotas !== null ? victorias + derrotas : 0
          return (
            <div key={cola} className="rangos-cola__fila">
              <dt className="rangos-cola__cola">{t(NOMBRE_COLA[cola])}</dt>
              <dd className="rangos-cola__datos">
                <InsigniaRango tier={rango?.tier} division={rango?.division} lp={rango?.lp} />
                {rango && total > 0 && (
                  <span className="rangos-cola__vd">
                    {t('lateral.vd').replace('{v}', String(victorias)).replace('{d}', String(derrotas))}
                    {' · '}
                    {t('lateral.wr').replace('{wr}', formatoPorcentaje((victorias ?? 0) / total, idioma))}
                  </span>
                )}
              </dd>
            </div>
          )
        })}
      </dl>
    </section>
  )
}

/** Campeones más jugados de la temporada; cada uno lleva a "tu estilo con…" (KAN-34). */
export function ResumenCampeones({
  campeones,
  region,
  riotId,
}: {
  campeones: ResumenCampeon[] | undefined
  region: CodigoRegion
  riotId: RiotId
}) {
  const { t, idioma } = useIdioma()
  const validos = (Array.isArray(campeones) ? campeones : []).filter(
    (c) => Number.isInteger(c?.campeonId) && c.campeonId > 0 && numero(c.partidas) !== null,
  )
  if (validos.length === 0) return <p className="lateral__vacio">{t('campeones.vacio')}</p>

  return (
    <ol className="lista-lateral">
      {validos.slice(0, CAMPEONES_VISIBLES).map((c) => {
        const winrate = numero(c.winrate)
        const kda = numero(c.kda)
        const nota = numero(c.notaPromedio)
        return (
          <li key={c.campeonId}>
            <Link className="lista-lateral__fila" to={rutaPersonaje(region, riotId, c.campeonId)}>
              <Campeon id={c.campeonId} />
              <span className="lista-lateral__datos">
                <span>{c.partidas === 1 ? t('campeones.partidaUna') : t('campeones.partidas').replace('{n}', String(c.partidas))}</span>
                {winrate !== null && <span>{t('lateral.wr').replace('{wr}', formatoPorcentaje(winrate / 100, idioma))}</span>}
                {kda !== null && <span>{t('campeones.kda').replace('{kda}', formatoNumero(kda, idioma, 2))}</span>}
                {nota !== null && <span>{t('campeones.nota').replace('{nota}', formatoNota(nota, idioma))}</span>}
              </span>
            </Link>
          </li>
        )
      })}
    </ol>
  )
}

/** Quienes jugaron en el mismo equipo al menos 2 Partidas de la temporada, con link a su Perfil. */
export function JugasteCon({ companeros, region }: { companeros: CompaneroFrecuente[] | undefined; region: CodigoRegion }) {
  const { t, idioma } = useIdioma()
  const validos = (Array.isArray(companeros) ? companeros : []).filter(
    (c) =>
      typeof c?.nombre === 'string' &&
      c.nombre !== '' &&
      typeof c.etiqueta === 'string' &&
      c.etiqueta !== '' &&
      numero(c.partidas) !== null,
  )
  if (validos.length === 0) return <p className="lateral__vacio">{t('jugasteCon.vacio')}</p>

  return (
    <ol className="lista-lateral">
      {validos.map((c) => {
        const winrate = numero(c.winrate)
        return (
          <li key={`${c.nombre}#${c.etiqueta}`}>
            <Link className="lista-lateral__fila" to={rutaPerfil(region, { nombre: c.nombre, etiqueta: c.etiqueta })}>
              <span className="lista-lateral__nombre">
                {c.nombre}
                <span className="perfil__etiqueta">#{c.etiqueta}</span>
              </span>
              <span className="lista-lateral__datos">
                <span>{t('jugasteCon.partidas').replace('{n}', String(c.partidas))}</span>
                {winrate !== null && <span>{t('lateral.wr').replace('{wr}', formatoPorcentaje(winrate / 100, idioma))}</span>}
              </span>
            </Link>
          </li>
        )
      })}
    </ol>
  )
}
