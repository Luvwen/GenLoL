import { useState } from 'react'
import { Link, useLoaderData, useRevalidator, type LoaderFunctionArgs } from 'react-router'
import { ApiError } from '../api/cliente'
import { ID_CAMPEON, obtenerRasgosPersonaje, type RasgosPersonaje } from '../api/perfiles'
import { Campeon } from '../componentes/Campeon'
import { Cargando, ErrorEstado, Vacio } from '../componentes/Estados'
import { RasgosEstilo } from '../componentes/RasgosEstilo'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { esRegion, type CodigoRegion } from '../regiones'
import { ROLES } from '../roles'
import { riotIdDeRuta, type RiotId } from '../riotId'
import { rutaPerfil } from '../rutas'
import { soloSiCambiaLaRuta } from './cargas'
import { NoEncontrada } from './NoEncontrada'

/** Tope para mostrar la espera: un Retry-After enorme no aporta. */
const ESPERA_MAXIMA_S = 3600

/** Resultado del GET de rasgos: cada desenlace es un estado de la pantalla, el loader nunca lanza. */
type Carga = { tipo: 'listo'; rasgos: RasgosPersonaje } | { tipo: 'perfilNoEncontrado' } | { tipo: 'error'; esperaSegundos?: number }

type DatosRuta =
  | { tipo: 'invalida' }
  | { tipo: 'valida'; region: CodigoRegion; riotId: RiotId; campeonId: number; carga: Carga }

/**
 * Loader de los rasgos con un personaje (KAN-62). La URL se valida antes de pedir nada; un
 * parámetro inválido es "no encontrada" sin llamar a la API.
 */
export async function cargarPersonaje({ params, request }: LoaderFunctionArgs): Promise<DatosRuta> {
  const riotId = params.riotId ? riotIdDeRuta(params.riotId) : null
  const { region, campeonId } = params
  if (!riotId || !esRegion(region) || !campeonId || !ID_CAMPEON.test(campeonId)) return { tipo: 'invalida' }
  const id = Number(campeonId)
  const carga = await obtenerRasgosPersonaje(region, riotId, id, request.signal).then(
    (rasgos): Carga => ({ tipo: 'listo', rasgos }),
    (e: unknown): Carga => {
      if (e instanceof ApiError && e.codigo === 'PERFIL_NO_ENCONTRADO') return { tipo: 'perfilNoEncontrado' }
      if (e instanceof ApiError && e.estado === 429)
        return { tipo: 'error', esperaSegundos: Math.min(e.reintentarEnSegundos ?? 60, ESPERA_MAXIMA_S) }
      return { tipo: 'error' }
    },
  )
  return { tipo: 'valida', region, riotId, campeonId: id, carga }
}

/** Datos de la ruta del perfil por personaje, para el router de la app y los tests. */
export const rutaDatosPersonaje = {
  loader: cargarPersonaje,
  shouldRevalidate: soloSiCambiaLaRuta,
  hydrateFallbackElement: <Cargando />,
}

/**
 * Rasgos del jugador con un personaje (KAN-34): sus últimas Partidas con él en el Rol que más jugó.
 */
export function PerfilPersonaje() {
  const datos = useLoaderData<typeof cargarPersonaje>()
  if (datos.tipo === 'invalida') return <NoEncontrada />
  const { region, riotId, campeonId } = datos
  return <PantallaPersonaje key={`${region}/${riotId.nombre}#${riotId.etiqueta}/${campeonId}`} datos={datos} />
}

function PantallaPersonaje({ datos }: { datos: Extract<DatosRuta, { tipo: 'valida' }> }) {
  const { region, riotId, campeonId, carga } = datos
  const { t } = useIdioma()
  const { revalidate } = useRevalidator()
  // Los datos de los que se espera reemplazo tras Reintentar: mientras sigan vigentes, se ve la carga.
  const [reintentando, setReintentando] = useState<DatosRuta | null>(null)

  const volver = (
    <Link to={rutaPerfil(region, riotId)} className="personaje__volver">
      <span aria-hidden="true">← </span>
      {t('personaje.volver')}
    </Link>
  )

  return (
    <div className="personaje">
      {volver}
      <header className="personaje__cabecera">
        <h1 className="personaje__titulo">
          <Campeon id={campeonId} />
        </h1>
        <p className="personaje__jugador">
          {riotId.nombre}
          <span className="personaje__etiqueta">#{riotId.etiqueta}</span>
        </p>
      </header>
      {reintentando === datos ? (
        <Cargando />
      ) : (
        <Contenido
          carga={carga}
          onReintentar={() => {
            setReintentando(datos)
            void revalidate()
          }}
        />
      )}
    </div>
  )
}

function Contenido({ carga, onReintentar }: { carga: Carga; onReintentar: () => void }) {
  const { t } = useIdioma()
  switch (carga.tipo) {
    case 'perfilNoEncontrado':
      return <Vacio texto={t('personaje.perfilNoEncontrado')} />
    case 'error':
      return (
        <ErrorEstado
          texto={
            carga.esperaSegundos !== undefined
              ? t('personaje.limite').replace('{segundos}', String(carga.esperaSegundos))
              : undefined
          }
          onReintentar={onReintentar}
        />
      )
    case 'listo': {
      const { rasgos } = carga
      if (rasgos.estado !== 'OK') return <Vacio texto={t('personaje.insuficientes')} />
      const rol = rasgos.rol && ROLES.has(rasgos.rol) ? t(`rol.${rasgos.rol}` as Clave) : null
      const base = (rol ? t('personaje.basado') : t('personaje.basadoSinRol'))
        .replace('{partidas}', String(rasgos.partidasUsadas))
        .replace('{rol}', rol ?? '')
      return (
        <section className="personaje__estilo" aria-labelledby="titulo-estilo-personaje">
          <h2 id="titulo-estilo-personaje" className="personaje__subtitulo">
            {t('rasgos.titulo')}
          </h2>
          <p className="personaje__base">{base}</p>
          <RasgosEstilo
            rasgos={{ estado: 'CLASIFICADO', fortalezas: rasgos.fortalezas, puntosDebiles: rasgos.puntosDebiles }}
            nivel={3}
          />
        </section>
      )
    }
  }
}
