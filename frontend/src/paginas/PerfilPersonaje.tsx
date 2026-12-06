import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError } from '../api/cliente'
import { ID_CAMPEON, obtenerRasgosPersonaje, type RasgosPersonaje } from '../api/perfiles'
import { Campeon } from '../componentes/Campeon'
import { Cargando, ErrorEstado, Vacio } from '../componentes/Estados'
import { RasgosEstilo } from '../componentes/RasgosEstilo'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { esRegion, type CodigoRegion } from '../regiones'
import { riotIdDeRuta, type RiotId } from '../riotId'
import { rutaPerfil } from '../rutas'
import { NoEncontrada } from './NoEncontrada'

const ROLES = new Set(['TOP', 'JUNGLE', 'MIDDLE', 'BOTTOM', 'UTILITY'])
/** Tope para mostrar la espera: un Retry-After enorme no aporta. */
const ESPERA_MAXIMA_S = 3600

/**
 * Rasgos del jugador con un personaje (KAN-34): sus últimas Partidas con él en el Rol que más jugó.
 * La URL se valida antes de pedir nada; un parámetro inválido es "no encontrada".
 */
export function PerfilPersonaje() {
  const { region, riotId, campeonId } = useParams()
  const id = riotId ? riotIdDeRuta(riotId) : null
  if (!id || !esRegion(region) || !campeonId || !ID_CAMPEON.test(campeonId)) return <NoEncontrada />
  return (
    <PantallaPersonaje key={`${region}/${riotId}/${campeonId}`} region={region} riotId={id} campeonId={Number(campeonId)} />
  )
}

type Carga =
  | { tipo: 'cargando' }
  | { tipo: 'listo'; rasgos: RasgosPersonaje }
  | { tipo: 'perfilNoEncontrado' }
  | { tipo: 'error'; esperaSegundos?: number }

function PantallaPersonaje({ region, riotId, campeonId }: { region: CodigoRegion; riotId: RiotId; campeonId: number }) {
  const { t } = useIdioma()
  const [carga, setCarga] = useState<Carga>({ tipo: 'cargando' })
  const [reintentos, setReintentos] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    obtenerRasgosPersonaje(region, riotId, campeonId, controller.signal).then(
      (rasgos) => setCarga({ tipo: 'listo', rasgos }),
      (e: unknown) => {
        if (controller.signal.aborted) return
        if (e instanceof ApiError && e.codigo === 'PERFIL_NO_ENCONTRADO') setCarga({ tipo: 'perfilNoEncontrado' })
        else if (e instanceof ApiError && e.estado === 429)
          setCarga({ tipo: 'error', esperaSegundos: Math.min(e.reintentarEnSegundos ?? 60, ESPERA_MAXIMA_S) })
        else setCarga({ tipo: 'error' })
      },
    )
    return () => controller.abort()
  }, [region, riotId, campeonId, reintentos])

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
      <Contenido
        carga={carga}
        onReintentar={() => {
          setCarga({ tipo: 'cargando' })
          setReintentos((n) => n + 1)
        }}
      />
    </div>
  )
}

function Contenido({ carga, onReintentar }: { carga: Carga; onReintentar: () => void }) {
  const { t } = useIdioma()
  switch (carga.tipo) {
    case 'cargando':
      return <Cargando />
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
