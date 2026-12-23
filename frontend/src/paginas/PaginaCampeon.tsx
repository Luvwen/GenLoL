import { useEffect, useState, type ReactNode } from 'react'
import { Link, useParams, useSearchParams } from 'react-router'
import { obtenerEstadisticasCampeon, type EstadisticasCampeon, type Tier } from '../api/campeones'
import { ApiError } from '../api/cliente'
import { urlsArte } from '../api/dataDragon'
import { HABILIDADES } from '../build'
import { BloquesCampeon } from '../componentes/BloquesCampeon'
import { useCatalogoCampeones, useEstadoCatalogo } from '../componentes/Campeon'
import { MuestraChica, Winrate } from '../componentes/CifrasCampeon'
import { Cargando, ErrorEstado } from '../componentes/Estados'
import { FiltrosCampeon } from '../componentes/FiltrosCampeon'
import { MedidasCampeon } from '../componentes/MedidasCampeon'
import { partesRango, TIERS_RIOT } from '../componentes/InsigniaRango'
import { ProveedorRecursos } from '../componentes/Recursos'
import { EncabezadoHabilidad, useHabilidadesCampeon } from '../componentes/TablaHabilidades'
import { formatoNumero } from '../formato'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { esRegion } from '../regiones'
import { ROLES } from '../roles'

/** La misma regla que valida el backend. */
const ID_CAMPEON = /^[1-9]\d{0,5}$/
/** Tope de la espera tras un 429 y la que se usa si no viene Retry-After. */
const ESPERA_MAXIMA_S = 3600
const ESPERA_POR_DEFECTO_S = 60
/** Cifra que todavía no llegó o que no existe (winrate sin partidas). */
const SIN_VALOR = '–'

type Resultado = { clave: string; datos: EstadisticasCampeon | null; error?: unknown }

/** Estadísticas de un campeón (KAN-110), con los filtros en la URL. */
export function PaginaCampeon() {
  const { campeonId } = useParams()
  if (!campeonId || !ID_CAMPEON.test(campeonId)) return <CampeonNoEncontrado />
  return (
    <ProveedorRecursos>
      <Ficha id={Number(campeonId)} />
    </ProveedorRecursos>
  )
}

function CampeonNoEncontrado() {
  const { t } = useIdioma()
  return (
    <div className="pagina-centrada">
      <h1>{t('campeon.noEncontrado')}</h1>
      <Link to="/campeones" className="enlace">
        {t('campeon.volver')}
      </Link>
    </div>
  )
}

function Ficha({ id }: { id: number }) {
  const { t, idioma } = useIdioma()
  const catalogo = useCatalogoCampeones()
  const { estado } = useEstadoCatalogo()

  // Los filtros viven en la URL. Un valor fuera de su lista cerrada se ignora: ni se envía ni se muestra.
  const [parametros, setParametros] = useSearchParams()
  const rolUrl = parametros.get('rol')?.toUpperCase()
  const rol = rolUrl && ROLES.has(rolUrl) ? rolUrl : undefined
  const tierUrl = parametros.get('tier')?.toUpperCase()
  const tier = (TIERS_RIOT as readonly string[]).includes(tierUrl ?? '') ? (tierUrl as Tier) : undefined
  const regionUrl = parametros.get('region')?.toLowerCase()
  const region = esRegion(regionUrl) ? regionUrl : undefined

  // Con el catálogo listo y sin ese id no hay nada que pedir (la API respondería todo en cero).
  const inexistente = estado === 'listo' && !catalogo?.has(id)
  const [intento, setIntento] = useState(0)
  const [resultado, setResultado] = useState<Resultado | null>(null)
  // Un resultado solo vale para la clave que lo pidió: con otra clave, los bloques están cargando.
  const clave = `${id}|${rol ?? ''}|${tier ?? ''}|${region ?? ''}|${intento}`

  useEffect(() => {
    if (inexistente) return
    const control = new AbortController()
    obtenerEstadisticasCampeon(id, { rol, tier, region }, control.signal).then(
      (datos) => {
        if (!control.signal.aborted) setResultado({ clave, datos })
      },
      (error: unknown) => {
        if (!control.signal.aborted) setResultado({ clave, datos: null, error })
      },
    )
    return () => control.abort()
  }, [id, rol, tier, region, clave, inexistente])

  const vigente = resultado?.clave === clave ? resultado : null
  const datos = vigente?.datos ?? null

  // Sin `rol` en la URL se marca el que aplicó la API; mientras carga o si falla, el último que aplicó
  // por su cuenta para este campeón (no el elegido en un filtro que ya no está).
  const [ultimo, setUltimo] = useState<{ id: number; rol: string | null }>({ id, rol: null })
  const aplicado = !rol && datos ? datos.rol : ultimo.id === id ? ultimo.rol : null
  if (ultimo.id !== id || ultimo.rol !== aplicado) setUltimo({ id, rol: aplicado })
  const marcado = rol ?? aplicado

  if (inexistente) return <CampeonNoEncontrado />
  if (estado === 'cargando') return <Cargando />

  const cambiarFiltro = (filtro: 'rol' | 'tier' | 'region', valor: string | undefined) => {
    const nuevos = new URLSearchParams(parametros)
    if (valor === undefined) nuevos.delete(filtro)
    else nuevos.set(filtro, valor)
    // Entrada nueva en el historial, sin saltar arriba.
    setParametros(nuevos, { preventScrollReset: true })
  }

  const campeon = catalogo?.get(id)
  const nombre = campeon?.nombre ?? t('partida.campeon').replace('{id}', String(id))

  // Lo que se está mirando: la posición y, si se filtró, el rango y el servidor.
  const contexto = [marcado && t(`rol.${marcado}` as Clave), tier && partesRango(t, tier)?.nombre, region && t(`region.${region}`)]
    .filter(Boolean)
    .join(', ')

  return (
    <div className="ficha-campeon">
      <Link to="/campeones" className="ficha-campeon__volver">
        <span aria-hidden="true">← </span>
        {t('campeon.volver')}
      </Link>
      <header className="ficha-campeon__cabecera">
        <Arte imagen={campeon?.imagen} />
        <Retrato imagen={campeon?.imagen} />
        <div className="ficha-campeon__identidad">
          <div className="ficha-campeon__titulo">
            <h1 className="ficha-campeon__nombre">{nombre}</h1>
            <p className="ficha-campeon__contexto">{contexto}</p>
          </div>
          <HabilidadesCabecera id={id} />
        </div>
        <dl className="ficha-campeon__cifras">
          <Cifra etiqueta={t('campeon.winrate')}>
            {datos && datos.winrate !== null ? <Winrate valor={datos.winrate} /> : SIN_VALOR}
          </Cifra>
          <Cifra etiqueta={t('campeon.partidas')}>
            {datos ? formatoNumero(datos.partidas, idioma) : SIN_VALOR}
            {datos && <MuestraChica partidas={datos.partidas} />}
          </Cifra>
          <Cifra etiqueta={t('campeon.guardadas')}>{datos ? formatoNumero(datos.partidas - datos.partidasMuestra, idioma) : SIN_VALOR}</Cifra>
          <Cifra etiqueta={t('campeon.muestraApex')}>{datos ? formatoNumero(datos.partidasMuestra, idioma) : SIN_VALOR}</Cifra>
        </dl>
        <MedidasCampeon datos={datos} conRango={tier !== undefined} />
      </header>

      <FiltrosCampeon rol={marcado} tier={tier} region={region} onCambio={cambiarFiltro} />

      {datos ? (
        <>
          <BloquesCampeon datos={datos} campeonId={id} />
          <p className="ficha-campeon__aclaracion">{t('campeon.aclaracion')}</p>
        </>
      ) : (
        <div className="ficha-campeon__espera">
          {vigente ? <ErrorCampeon key={clave} error={vigente.error} onReintentar={() => setIntento((n) => n + 1)} /> : <Cargando />}
        </div>
      )}
    </div>
  )
}

function Cifra({ etiqueta, children }: { etiqueta: string; children: ReactNode }) {
  return (
    <div className="ficha-campeon__cifra">
      <dt>{etiqueta}</dt>
      <dd>{children}</dd>
    </div>
  )
}

/** Arte del campeón detrás de la cabecera; decorativo: sin él queda el fondo liso. */
function Arte({ imagen }: { imagen?: string }) {
  const [rotas, setRotas] = useState<readonly string[]>([])
  const url = imagen ? urlsArte(imagen).find((u) => !rotas.includes(u)) : undefined
  if (!url) return null
  return <img className="ficha-campeon__arte" src={url} alt="" referrerPolicy="no-referrer" onError={() => setRotas((r) => [...r, url])} />
}

/** Q, W, E y R del campeón. Sin íconos (cargando o falla) no se muestra: las letras solas no dicen nada. */
function HabilidadesCabecera({ id }: { id: number }) {
  const { t } = useIdioma()
  const iconos = useHabilidadesCampeon(id)
  if (!iconos) return null
  return (
    <ul className="ficha-campeon__habilidades" aria-label={t('campeon.habilidades')}>
      {HABILIDADES.map((letra, i) => (
        <li key={letra}>
          <EncabezadoHabilidad letra={letra} habilidad={iconos[i] ?? null} />
        </li>
      ))}
    </ul>
  )
}

/** Decorativo: el nombre va al lado. Sin catálogo o con la imagen rota, un marcador del mismo tamaño. */
function Retrato({ imagen }: { imagen?: string }) {
  const [rota, setRota] = useState<string | null>(null)
  if (!imagen || rota === imagen) return <span className="ficha-campeon__retrato" aria-hidden="true" data-testid="campeon-marcador" />
  return (
    <img
      className="ficha-campeon__retrato"
      src={imagen}
      alt=""
      width={96}
      height={96}
      referrerPolicy="no-referrer"
      onError={() => setRota(imagen)}
    />
  )
}

/** Con 429, Reintentar queda deshabilitado hasta que pase la espera. */
function ErrorCampeon({ error, onReintentar }: { error: unknown; onReintentar: () => void }) {
  const { t } = useIdioma()
  const espera =
    error instanceof ApiError && error.estado === 429
      ? Math.min(error.reintentarEnSegundos ?? ESPERA_POR_DEFECTO_S, ESPERA_MAXIMA_S)
      : undefined
  const [esperando, setEsperando] = useState(espera !== undefined)

  useEffect(() => {
    if (espera === undefined) return
    const reloj = setTimeout(() => setEsperando(false), espera * 1000)
    return () => clearTimeout(reloj)
  }, [espera])

  return (
    <ErrorEstado
      texto={espera !== undefined ? t('personaje.limite').replace('{segundos}', String(espera)) : undefined}
      onReintentar={onReintentar}
      reintentarDeshabilitado={esperando}
    />
  )
}
