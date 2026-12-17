import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import {
  COLAS_RANGO,
  PERIODOS_LP,
  PERIODO_LP_POR_DEFECTO,
  obtenerResumen,
  obtenerSerieLp,
  type ColaRango,
  type CompaneroFrecuente,
  type Perfil,
  type PeriodoLp,
  type PuntoLp,
  type Resumen,
  type ResumenCampeon,
} from '../api/perfiles'
import { formatoNota, formatoNumero, formatoPorcentaje } from '../formato'
import { useIdioma } from '../i18n/idioma'
import { claseNivel, nivelDeKda, nivelDeNota, nivelDeWinrate } from '../niveles'
import type { CodigoRegion } from '../regiones'
import type { RiotId } from '../riotId'
import { rutaPerfil, rutaPersonaje } from '../rutas'
import { Campeon } from './Campeon'
import { Cargando, ErrorEstado } from './Estados'
import { GraficoLp } from './GraficoLp'
import { NOMBRE_COLA, TarjetaRango } from './TarjetaRango'

/** Filas de campeones visibles en la columna: el resto queda para la pestaña de campeones. */
const CAMPEONES_VISIBLES = 7

type Props = {
  perfil: Perfil
  region: CodigoRegion
  riotId: RiotId
  /** Cambia con cada Actualización: vuelve a pedir el gráfico y los resúmenes. */
  recarga: number
}

/** Columna lateral del Perfil (KAN-42): tarjeta de rango, gráfico de LP, campeones y "jugaste con". */
export function ColumnaLateral({ perfil, region, riotId, recarga }: Props) {
  const { t } = useIdioma()
  const [cola, setCola] = useState<ColaRango>(420)
  const [periodo, setPeriodo] = useState<PeriodoLp>(PERIODO_LP_POR_DEFECTO)
  const serie = useConsulta(
    (signal) => obtenerSerieLp(region, riotId, cola, periodo, signal),
    [region, riotId, cola, periodo, recarga],
  )
  const resumen = useConsulta((signal) => obtenerResumen(region, riotId, cola, signal), [region, riotId, cola, recarga])

  return (
    <aside className="lateral" aria-label={t('lateral.titulo')}>
      <TarjetaRango perfil={perfil} />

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
          {(periodo === 1 ? t('lp.titulo24h') : t('lp.titulo'))
            .replace('{cola}', t(NOMBRE_COLA[cola]))
            .replace('{dias}', String(periodo))}
        </h2>
        <div className="lateral__selector lateral__selector--periodo" role="group" aria-label={t('lp.periodo')}>
          {PERIODOS_LP.map((opcion) => (
            <button
              key={opcion}
              type="button"
              className="lateral__opcion"
              aria-pressed={periodo === opcion}
              onClick={() => setPeriodo(opcion)}
            >
              {t(`lp.periodo.${opcion}`)}
            </button>
          ))}
        </div>
        <Estado consulta={serie}>{(datos: PuntoLp[]) => <GraficoLp serie={datos} periodo={periodo} />}</Estado>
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

/** Nota promedio desde la que la fila lleva el borde de excelencia (KAN-57). */
const NOTA_EXCELENTE = 9

/**
 * Campeones más jugados de la temporada (KAN-57); cada uno lleva a "tu estilo con…" (KAN-34).
 * Fila: [ícono] Nombre / CS (CS/min) · KDA / K/D/A · % de victorias / partidas · Nota (4ª columna,
 * "—" sin Nota), todo por Partida. KDA, % y Nota con la escala de KAN-55; con Nota promedio ≥ 9, borde de excelencia.
 */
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

  const decimal = (v: number | null) => (v === null ? '–' : formatoNumero(v, idioma, 1))
  return (
    <ol className="lista-lateral lista-lateral--campeones">
      {/* Encabezado de columnas (KAN-104), solo visual: cada celda ya se anuncia con su propio texto para
          lectores, y como ítem de la lista se leería como un campeón más. */}
      <li className="lista-lateral__encabezado" aria-hidden="true">
        <div className="lista-lateral__fila fila-campeon fila-campeon--encabezado">
          <span className="fila-campeon__celda">{t('campeones.columnaCampeon')}</span>
          <span className="fila-campeon__celda fila-campeon__celda--numero">{t('campeones.columnaKda')}</span>
          <span className="fila-campeon__celda fila-campeon__celda--numero">{t('campeones.columnaWl')}</span>
          <span className="fila-campeon__celda fila-campeon__celda--numero">{t('partida.nota')}</span>
        </div>
      </li>
      {validos.slice(0, CAMPEONES_VISIBLES).map((c) => {
        const winrate = numero(c.winrate)
        const kda = numero(c.kda)
        const nota = numero(c.notaPromedio)
        const cs = numero(c.csPromedio)
        const csPorMinuto = numero(c.csPorMinuto)
        const excelente = nota !== null && nota >= NOTA_EXCELENTE
        return (
          <li key={c.campeonId}>
            <Link
              className={`lista-lateral__fila fila-campeon${excelente ? ' borde-excelencia' : ''}`}
              to={rutaPersonaje(region, riotId, c.campeonId)}
            >
              <span className="fila-campeon__celda">
                <span className="fila-campeon__nombre">
                  <Campeon id={c.campeonId} />
                </span>
                <span className="fila-campeon__detalle">
                  {cs === null ? '–' : t('campeones.cs').replace('{cs}', formatoNumero(cs, idioma)).replace('{porMin}', decimal(csPorMinuto))}
                </span>
              </span>
              <span className="fila-campeon__celda fila-campeon__celda--numero">
                <span className={claseNivel(nivelDeKda(kda))}>{kda === null ? '–' : t('campeones.kda').replace('{kda}', formatoNumero(kda, idioma, 2))}</span>
                <span className="fila-campeon__detalle">
                  <span className="solo-lector">{t('campeones.kdaLector')} </span>
                  {[c.asesinatosPromedio, c.muertesPromedio, c.asistenciasPromedio].map((v) => decimal(numero(v))).join('/')}
                </span>
              </span>
              <span className="fila-campeon__celda fila-campeon__celda--numero">
                <span className={claseNivel(nivelDeWinrate(winrate))}>
                  {winrate === null ? '–' : formatoPorcentaje(winrate / 100, idioma)}
                  <span className="solo-lector"> {t('campeones.victoriasLector')}</span>
                </span>
                <span className="fila-campeon__detalle">
                  {c.partidas === 1 ? t('campeones.partidaUna') : t('campeones.partidas').replace('{n}', String(c.partidas))}
                </span>
              </span>
              <span className="fila-campeon__celda fila-campeon__celda--numero">
                {nota === null ? (
                  <span className="fila-campeon__detalle">
                    <span aria-hidden="true">—</span>
                    <span className="solo-lector">{t('partida.nota')}: –</span>
                  </span>
                ) : (
                  <span className={`fila-campeon__nota ${claseNivel(nivelDeNota(nota))}`}>
                    <span className="solo-lector">{t('partida.nota')} </span>
                    {formatoNota(nota, idioma)}
                  </span>
                )}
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
