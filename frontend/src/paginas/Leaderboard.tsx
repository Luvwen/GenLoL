import { useCallback, useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import { obtenerLeaderboard, type ColaLeaderboard, type Leaderboard as Datos, type RegionLeaderboard } from '../api/leaderboard'
import { useCatalogoCampeones } from '../componentes/Campeon'
import { Cargando, ErrorEstado, Vacio } from '../componentes/Estados'
import { FiltrosLeaderboard } from '../componentes/FiltrosLeaderboard'
import { PaginacionLeaderboard } from '../componentes/PaginacionLeaderboard'
import { TablaLeaderboard } from '../componentes/TablaLeaderboard'
import { esIdCampeon } from '../idCampeon'
import { useIdioma } from '../i18n/idioma'
import { ROLES } from '../roles'

type Resultado = { clave: string; datos: Datos | null }

/** Leaderboard Apex (KAN-92): Master, Grandmaster y Challenger por cola y región, paginado de a 100. */
export function Leaderboard() {
  const { t, idioma } = useIdioma()
  const [cola, setCola] = useState<ColaLeaderboard>('solo')
  const [region, setRegion] = useState<RegionLeaderboard | 'todas'>('todas')
  const [pagina, setPagina] = useState(0)
  const [resultado, setResultado] = useState<Resultado | null>(null)
  const [intento, setIntento] = useState(0)
  // Rol y campeón viven en la URL (atrás/adelante los recupera). Lo inválido se ignora: el rol sale de una
  // lista cerrada y el campeón es un id numérico; con el catálogo cargado también debe pertenecer a él. Sin catálogo
  // (cargando, cambio de idioma o Data Dragon caído) se conserva el id: el backend lo valida igual.
  const [parametros, setParametros] = useSearchParams()
  const catalogo = useCatalogoCampeones()
  const rolUrl = parametros.get('rol')
  const rol = rolUrl !== null && ROLES.has(rolUrl) ? rolUrl : undefined
  const campeonUrl = parametros.get('campeon')
  const campeonNum = campeonUrl !== null && esIdCampeon(campeonUrl) ? Number(campeonUrl) : undefined
  const campeon = campeonNum !== undefined && (catalogo === null || catalogo.has(campeonNum)) ? campeonNum : undefined
  const hayFiltro = rol !== undefined || campeon !== undefined

  // Atrás/adelante cambian rol o campeón sin pasar por los selectores: la página vuelve a 0.
  const filtroActual = `${rol ?? ''}|${campeon ?? ''}`
  const [filtroPrevio, setFiltroPrevio] = useState(filtroActual)
  if (filtroPrevio !== filtroActual) {
    setFiltroPrevio(filtroActual)
    setPagina(0)
  }

  const cambiarUrl = (clave: 'rol' | 'campeon', valor: string | undefined) => {
    const nuevos = new URLSearchParams(parametros)
    if (valor === undefined) nuevos.delete(clave)
    else nuevos.set(clave, valor)
    setParametros(nuevos)
  }

  // Un resultado solo vale para la clave que lo pidió: con otra clave, la pantalla está cargando.
  const clave = `${cola}|${region}|${pagina}|${rol ?? ''}|${campeon ?? ''}|${intento}`

  useEffect(() => {
    const control = new AbortController()
    obtenerLeaderboard({ cola, region, pagina, rol, campeon }, control.signal).then(
      (datos) => setResultado({ clave, datos }),
      () => {
        if (!control.signal.aborted) setResultado({ clave, datos: null })
      },
    )
    return () => control.abort()
  }, [cola, region, pagina, rol, campeon, clave])

  const vigente = resultado?.clave === clave ? resultado : null
  const datos = vigente?.datos ?? null
  const vacio = datos !== null && datos.jugadores.length === 0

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
        rol={rol}
        onRol={(r) => cambiarUrl('rol', r)}
        campeon={campeon}
        onCampeon={(c) => cambiarUrl('campeon', c === undefined ? undefined : String(c))}
      />
      {hayFiltro && (
        <p className="leaderboard__parcial" aria-hidden="true">
          {t('leaderboard.parcial')}
        </p>
      )}
      {actualizado && <p className="leaderboard__actualizado">{t('leaderboard.actualizado').replace('{fecha}', actualizado)}</p>}
      {!vigente && <Cargando />}
      {vigente && !datos && <ErrorEstado onReintentar={reintentar} />}
      {vacio && (
        <div aria-hidden="true">
          <Vacio texto={t(hayFiltro ? 'leaderboard.vacioFiltrado' : 'leaderboard.vacio')} />
        </div>
      )}
      {/* Regiones vivas siempre montadas y fuera del grid (solo-lector es absoluta): el lector anuncia el aviso y el
          vacío cuando cambia su texto. Las copias visibles van con aria-hidden para no leerse dos veces. */}
      <p className="solo-lector" role="status">
        {hayFiltro ? t('leaderboard.parcial') : ''}
      </p>
      <p className="solo-lector" role="status">
        {vacio ? t(hayFiltro ? 'leaderboard.vacioFiltrado' : 'leaderboard.vacio') : ''}
      </p>
      {datos && datos.jugadores.length > 0 && (
        <>
          <TablaLeaderboard jugadores={datos.jugadores} />
          <PaginacionLeaderboard pagina={pagina} totalPaginas={datos.totalPaginas} onCambio={setPagina} />
        </>
      )}
    </div>
  )
}
