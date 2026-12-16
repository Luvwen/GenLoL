import { useCallback, useEffect, useState } from 'react'
import { obtenerLeaderboard, type ColaLeaderboard, type Leaderboard as Datos, type RegionLeaderboard } from '../api/leaderboard'
import { Cargando, ErrorEstado, Vacio } from '../componentes/Estados'
import { FiltrosLeaderboard } from '../componentes/FiltrosLeaderboard'
import { PaginacionLeaderboard } from '../componentes/PaginacionLeaderboard'
import { TablaLeaderboard } from '../componentes/TablaLeaderboard'
import { useIdioma } from '../i18n/idioma'

type Resultado = { clave: string; datos: Datos | null }

/** Leaderboard Apex (KAN-92): Master, Grandmaster y Challenger por cola y región, paginado de a 100. */
export function Leaderboard() {
  const { t, idioma } = useIdioma()
  const [cola, setCola] = useState<ColaLeaderboard>('solo')
  const [region, setRegion] = useState<RegionLeaderboard | 'todas'>('todas')
  const [pagina, setPagina] = useState(0)
  const [resultado, setResultado] = useState<Resultado | null>(null)
  const [intento, setIntento] = useState(0)

  // Un resultado solo vale para la clave que lo pidió: con otra clave, la pantalla está cargando.
  const clave = `${cola}|${region}|${pagina}|${intento}`

  useEffect(() => {
    const control = new AbortController()
    obtenerLeaderboard({ cola, region, pagina }, control.signal).then(
      (datos) => setResultado({ clave, datos }),
      () => {
        if (!control.signal.aborted) setResultado({ clave, datos: null })
      },
    )
    return () => control.abort()
  }, [cola, region, pagina, clave])

  const vigente = resultado?.clave === clave ? resultado : null
  const datos = vigente?.datos ?? null

  const reintentar = useCallback(() => setIntento((n) => n + 1), [])

  const actualizado =
    datos?.actualizadoEn && !Number.isNaN(Date.parse(datos.actualizadoEn))
      ? new Intl.DateTimeFormat(idioma, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(datos.actualizadoEn))
      : null

  return (
    <div className="leaderboard">
      <h1>{t('nav.leaderboard')}</h1>
      <p className="leaderboard__descripcion">{t('leaderboard.descripcion')}</p>
      <FiltrosLeaderboard
        cola={cola}
        region={region}
        onCola={(c) => {
          setCola(c)
          setPagina(0)
        }}
        onRegion={(r) => {
          setRegion(r)
          setPagina(0)
        }}
      />
      {actualizado && <p className="leaderboard__actualizado">{t('leaderboard.actualizado').replace('{fecha}', actualizado)}</p>}
      {!vigente && <Cargando />}
      {vigente && !datos && <ErrorEstado onReintentar={reintentar} />}
      {datos &&
        (datos.jugadores.length === 0 ? (
          <Vacio texto={t('leaderboard.vacio')} />
        ) : (
          <>
            <TablaLeaderboard jugadores={datos.jugadores} />
            <PaginacionLeaderboard pagina={pagina} totalPaginas={datos.totalPaginas} onCambio={setPagina} />
          </>
        ))}
    </div>
  )
}
