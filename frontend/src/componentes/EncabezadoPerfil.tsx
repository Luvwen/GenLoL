import { useEffect, useState } from 'react'
import { cargarVersion, esIconoId, urlIcono } from '../api/dataDragon'
import type { Cola, FormaReciente, Perfil, Rango, RangoTemporada, ResultadoActualizacion } from '../api/perfiles'
import { formatoNota, formatoNumero, formatoPorcentaje } from '../formato'
import type { Clave } from '../i18n/es'
import { useIdioma, type Idioma } from '../i18n/idioma'
import { esRegion, type CodigoRegion } from '../regiones'
import type { RiotId } from '../riotId'
import { BotonActualizar } from './BotonActualizar'
import { InsigniaRango } from './InsigniaRango'

/** Colas con rango, en el orden en que se muestran. */
const COLAS_RANGO = [420, 440] as const
const NOMBRE_COLA: Record<number, Clave> = { 420: 'cola.soloDuo', 440: 'cola.flex' }

type Props = {
  perfil: Perfil
  region: CodigoRegion
  riotId: RiotId
  onActualizado: (resultado: ResultadoActualizacion) => void
  /** Para tests: reemplaza la versión de Data Dragon. */
  cargarVersionIcono?: (idioma: Idioma) => Promise<string>
  /** Para tests. */
  ahora?: () => number
}

/**
 * Encabezado del Perfil (KAN-41): rangos actuales y por temporada, ícono y nivel, Riot ID, región,
 * "actualizado hace X" con Actualizar, y forma reciente. Todo lo de la API se muestra como texto.
 */
export function EncabezadoPerfil({ perfil, region, riotId, onActualizado, cargarVersionIcono, ahora = Date.now }: Props) {
  const { t, idioma } = useIdioma()
  const regionPerfil = esRegion(perfil.region) ? perfil.region : region
  // "Actualizado hace X" se vuelve a medir cada minuto mientras la pantalla está abierta.
  const [momento, setMomento] = useState(ahora)
  useEffect(() => {
    const id = setInterval(() => setMomento(ahora()), 60_000)
    return () => clearInterval(id)
  }, [ahora])

  return (
    <header className="encabezado-perfil tarjeta">
      <ul className="encabezado-perfil__rangos" aria-label={t('perfil.rangos')}>
        {COLAS_RANGO.map((cola) => {
          const rango = rangoDe(perfil.rangos, cola)
          return (
            <li key={cola}>
              <InsigniaRango tier={rango?.tier} division={rango?.division} lp={rango?.lp} contexto={t(NOMBRE_COLA[cola])} />
            </li>
          )
        })}
        {temporadasValidas(perfil.temporadas).map((temporada) => (
          <li key={`${temporada.temporada}/${temporada.cola.id}`} className="encabezado-perfil__temporada">
            <InsigniaRango
              tier={temporada.tier}
              division={temporada.division}
              contexto={`${temporada.temporada} ${nombreCola(temporada.cola, t)}`}
            />
          </li>
        ))}
      </ul>

      <div className="encabezado-perfil__identidad">
        <IconoPerfil iconoId={perfil.iconoId} nivel={perfil.nivel} nombre={perfil.nombre} cargar={cargarVersionIcono} />
        <div className="encabezado-perfil__textos">
          <h1 className="perfil__nombre">
            {perfil.nombre}
            <span className="perfil__etiqueta">#{perfil.etiqueta}</span>
          </h1>
          <p className="perfil__region">{t(`region.${regionPerfil}`)}</p>
          <p className="encabezado-perfil__actualizado">{textoActualizado(perfil.ultimaActualizacion, momento, idioma, t)}</p>
        </div>
        <BotonActualizar
          region={region}
          riotId={riotId}
          proximaActualizacion={perfil.proximaActualizacion}
          onActualizado={onActualizado}
        />
      </div>

      <Forma forma={perfil.forma} />
    </header>
  )
}

type T = ReturnType<typeof useIdioma>['t']

function rangoDe(rangos: Rango[] | undefined, cola: number): Rango | undefined {
  return Array.isArray(rangos) ? rangos.find((r) => r?.cola?.id === cola) : undefined
}

function temporadasValidas(temporadas: RangoTemporada[] | undefined): RangoTemporada[] {
  if (!Array.isArray(temporadas)) return []
  return temporadas.filter((t) => typeof t?.temporada === 'string' && typeof t.cola?.id === 'number')
}

function nombreCola(cola: Cola, t: T): string {
  const clave = NOMBRE_COLA[cola.id]
  return clave ? t(clave) : typeof cola.nombre === 'string' ? cola.nombre : ''
}

/** "Actualizado hace 5 minutos". Un instante futuro (reloj local atrasado) cuenta como "ahora". */
export function textoActualizado(iso: string | null, ahora: number, idioma: Idioma, t: T): string {
  const instante = iso ? Date.parse(iso) : Number.NaN
  if (Number.isNaN(instante)) return t('perfil.sinActualizar')
  const segundos = Math.max(0, Math.round((ahora - instante) / 1000))
  const formato = new Intl.RelativeTimeFormat(idioma, { numeric: 'auto' })
  const unidades: [Intl.RelativeTimeFormatUnit, number][] = [
    ['day', 86_400],
    ['hour', 3_600],
    ['minute', 60],
  ]
  const [unidad, tamano] = unidades.find(([, tamano]) => segundos >= tamano) ?? ['second', 1]
  const valor = unidad === 'second' ? 0 : Math.floor(segundos / tamano)
  return t('perfil.actualizado').replace('{tiempo}', formato.format(-valor, unidad))
}

type PropsIcono = {
  iconoId: number | null | undefined
  nivel: number | null | undefined
  nombre: string
  cargar?: (idioma: Idioma) => Promise<string>
}

/** Ícono de invocador con el nivel encima. Sin ícono válido, o si la imagen falla, queda la inicial. */
export function IconoPerfil({ iconoId, nivel, nombre, cargar = cargarVersion }: PropsIcono) {
  const { t, idioma } = useIdioma()
  const [version, setVersion] = useState<string | null>(null)
  const [rota, setRota] = useState<string | null>(null)
  const idValido = esIconoId(iconoId)

  useEffect(() => {
    // Sin un id entero válido no se pide nada a Data Dragon.
    if (!idValido) return
    let vigente = true
    cargar(idioma).then(
      (v) => {
        if (vigente) setVersion(v)
      },
      () => {
        // Data Dragon caído: queda la inicial.
      },
    )
    return () => {
      vigente = false
    }
  }, [idValido, idioma, cargar])

  const url = idValido ? urlIcono(version, iconoId) : null
  const nivelValido = typeof nivel === 'number' && Number.isInteger(nivel) && nivel > 0 ? nivel : null

  return (
    <div className="icono-perfil">
      {url && rota !== url ? (
        // Decorativa: el nombre va al lado como texto.
        <img
          className="icono-perfil__imagen"
          src={url}
          alt=""
          width={72}
          height={72}
          referrerPolicy="no-referrer"
          onError={() => setRota(url)}
        />
      ) : (
        <span className="icono-perfil__imagen icono-perfil__reemplazo" aria-hidden="true" data-testid="icono-reemplazo">
          {Array.from(nombre.trim())[0]?.toUpperCase() ?? ''}
        </span>
      )}
      {nivelValido !== null && (
        <span className="icono-perfil__nivel">
          <span className="solo-lector">{t('perfil.nivel')} </span>
          {nivelValido}
        </span>
      )}
    </div>
  )
}

const numero = (v: unknown): number | null => (typeof v === 'number' && Number.isFinite(v) ? v : null)

/** Forma reciente con el N real; sin Partidas evaluables, un texto en lugar de ceros. */
function Forma({ forma }: { forma: FormaReciente | null | undefined }) {
  const { t, idioma } = useIdioma()
  const partidas = numero(forma?.partidas)
  if (!forma || partidas === null || partidas <= 0) {
    return <p className="encabezado-perfil__forma-vacia">{t('forma.sinPartidas')}</p>
  }
  const winrate = numero(forma.winrate)
  const nota = numero(forma.notaPromedio)
  const puesto = numero(forma.puestoPromedio)

  return (
    <section className="forma" aria-labelledby="forma-titulo">
      <h2 id="forma-titulo" className="forma__titulo">
        {t(partidas === 1 ? 'forma.tituloUna' : 'forma.titulo').replace('{n}', String(partidas))}
      </h2>
      <dl className="forma__datos">
        <div className="forma__dato">
          <dt>{t('forma.winrate')}</dt>
          <dd>{winrate === null ? '–' : formatoPorcentaje(winrate / 100, idioma)}</dd>
        </div>
        <div className="forma__dato">
          <dt>{t('forma.nota')}</dt>
          <dd>{nota === null ? '–' : formatoNota(nota, idioma)}</dd>
        </div>
        <div className="forma__dato">
          <dt>{t('forma.puesto')}</dt>
          <dd>{puesto === null ? '–' : formatoNumero(puesto, idioma, 1)}</dd>
        </div>
      </dl>
    </section>
  )
}
