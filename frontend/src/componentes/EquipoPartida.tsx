import { useId } from 'react'
import { Link } from 'react-router'
import type { Equipo, Participante, RangoParticipante } from '../api/partidas'
import { anchoDano } from '../detalle'
import { formatoNota, formatoNumero } from '../formato'
import { claseNivel, nivelDeNota } from '../niveles'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { esRegion, type CodigoRegion } from '../regiones'
import { rutaPerfil } from '../rutas'
import { RetratoCampeon } from './Campeon'
import { IconoRecurso } from './Recursos'
import { claveDeTier, type EstadoRangos } from './Rangos'

const SLOTS = 7
const OBJETIVOS = ['torres', 'inhibidores', 'dragones', 'heraldos', 'barones'] as const
const SIN_DATO = '—'

/** La región de la Partida es el prefijo de su id (LA2_123 -> la2); sin región válida no hay enlace al Perfil. */
export function regionDePartida(id: string): CodigoRegion | null {
  const prefijo = id.split('_')[0]?.toLowerCase()
  return esRegion(prefijo) ? prefijo : null
}

/**
 * Un equipo del detalle (KAN-49, KAN-80): resultado, objetivos y una fila por Participante con campeón,
 * hechizos, runas, Riot ID y rango, Nota y Puesto, KDA, daño hecho y recibido, centinelas, CS e ítems.
 * Los duos llevan anillo y "D". En contenedores angostos la tabla hace scroll horizontal.
 */
export function EquipoPartida({
  equipo,
  participantes,
  maximoDano,
  maximoRecibido = 0,
  duracionSegundos = 0,
  region = null,
  rangos = { tipo: 'error' },
  elegido,
  nivel = 2,
  onElegir,
}: {
  equipo: Equipo
  participantes: Participante[]
  /** El mayor daño a campeones de la Partida: la barra es relativa a él. */
  maximoDano: number
  /** El mayor daño recibido de la Partida. */
  maximoRecibido?: number
  duracionSegundos?: number
  region?: CodigoRegion | null
  rangos?: EstadoRangos
  elegido: Participante | undefined
  /** Nivel del título: 2 en la página de la Partida, 3 dentro de una fila del historial. */
  nivel?: 2 | 3
  onElegir: (p: Participante) => void
}) {
  const { t, idioma } = useIdioma()
  const color = equipo.equipo === 100 ? 'azul' : 'rojo'
  // Con varias Partidas abiertas en el historial, un id fijo se repetiría.
  const idTitulo = useId()
  const Titulo = `h${nivel}` as const
  const minutos = duracionSegundos / 60
  const numero = (n: number | null | undefined) => (n == null || !Number.isFinite(n) ? SIN_DATO : formatoNumero(n, idioma))
  return (
    // En el historial es un grupo: con varias Partidas abiertas, las regiones repetirían su nombre.
    <section
      className={`equipo-partida equipo-partida--${color} equipo-partida--${equipo.gano ? 'victoria' : 'derrota'}`}
      role={nivel === 3 ? 'group' : undefined}
      aria-labelledby={idTitulo}
    >
      <header className="equipo-partida__cabecera">
        <Titulo id={idTitulo} className="equipo-partida__titulo">
          {t(color === 'azul' ? 'detalle.equipoAzul' : 'detalle.equipoRojo')} <span aria-hidden="true">·</span>{' '}
          <span className={`equipo-partida__resultado equipo-partida__resultado--${equipo.gano ? 'victoria' : 'derrota'}`}>
            {t(equipo.gano ? 'partida.victoria' : 'partida.derrota')}
          </span>
        </Titulo>
        <dl className="equipo-partida__objetivos">
          <div>
            <dt>{t('detalle.kills')}</dt>
            <dd>{equipo.asesinatos}</dd>
          </div>
          {OBJETIVOS.map((o) => (
            <div key={o}>
              <dt>{t(`detalle.objetivo.${o}` as Clave)}</dt>
              <dd>{equipo[o] ?? '–'}</dd>
            </div>
          ))}
        </dl>
      </header>

      <div className="equipo-partida__tabla">
        <ol className="equipo-partida__jugadores">
          {participantes.map((p, i) => {
            const actual = p === elegido
            const hecho = anchoDano(p.danoCampeones, maximoDano)
            const tieneRecibido = p.danoRecibido != null && Number.isFinite(p.danoRecibido)
            const recibido = tieneRecibido ? anchoDano(p.danoRecibido as number, maximoRecibido) : 0
            const completo = `${p.nombre}#${p.etiqueta}`
            const ratio = p.muertes === 0 ? t('equipos.perfecto') : formatoNumero((p.asesinatos + p.asistencias) / p.muertes, idioma, 2)
            const csMin = minutos > 0 ? formatoNumero(p.cs / minutos, idioma, 1) : SIN_DATO
            const centinelas = [p.centinelasControl, p.centinelasColocadas, p.centinelasDestruidas]
            const sinCentinelas = centinelas.every((c) => c == null)
            const textoCentinelas = sinCentinelas ? SIN_DATO : centinelas.map(numero).join(' / ')
            return (
              <li key={i} className={`participante${actual ? ' participante--actual' : ''}${p.duo ? ' participante--duo' : ''}`}>
                <span className="participante__retrato">
                  <RetratoCampeon id={p.campeonId} tamano={32} />
                  {p.nivelCampeon != null && (
                    <span className="participante__nivel">
                      <span className="solo-lector">{t('partida.nivel')} </span>
                      {p.nivelCampeon}
                    </span>
                  )}
                </span>

                <span className="participante__build">
                  <span className="equipo-partida__pila">
                    <IconoRecurso tipo="hechizos" id={p.hechizo1} tamano={20} />
                    <IconoRecurso tipo="hechizos" id={p.hechizo2} tamano={20} />
                  </span>
                  <span className="equipo-partida__pila">
                    <IconoRecurso tipo="runas" id={p.runaPrincipal} tamano={20} />
                    <IconoRecurso tipo="runas" id={p.estiloSecundario} tamano={20} />
                  </span>
                </span>

                <span className="participante__quien">
                  <span className="participante__nombre-bloque">
                    <button
                      type="button"
                      className="participante__nombre"
                      title={completo}
                      aria-pressed={actual}
                      onClick={() => onElegir(p)}
                    >
                      {p.nombre}
                      <span className="participante__etiqueta">#{p.etiqueta}</span>
                    </button>
                    {region && (
                      <Link
                        className="participante__perfil"
                        to={rutaPerfil(region, { nombre: p.nombre, etiqueta: p.etiqueta })}
                        aria-label={t('equipos.perfilDe').replace('{jugador}', completo)}
                        title={t('equipos.perfilDe').replace('{jugador}', completo)}
                      >
                        <span aria-hidden="true">↗</span>
                      </Link>
                    )}
                    {p.duo && (
                      <span className="participante__duo">
                        <span aria-hidden="true">D</span>
                        <span className="solo-lector">{t('partida.duo')}</span>
                      </span>
                    )}
                  </span>
                  <RangoJugador participante={p} rangos={rangos} />
                </span>

                <span className="participante__nota">
                  <NotaYPuesto participante={p} />
                </span>

                <span className="participante__kda">
                  <span className="participante__kda-valor">
                    <span className="solo-lector">{t('partida.kda')} </span>
                    {p.asesinatos} / {p.muertes} / {p.asistencias}
                  </span>
                  <span className="participante__ratio">{ratio}</span>
                </span>

                <span className="participante__danos">
                  <MedidorDano
                    etiqueta={t('equipos.danoHecho')}
                    valor={Number.isFinite(p.danoCampeones) ? p.danoCampeones : null}
                    maximo={maximoDano}
                    ancho={hecho}
                    texto={numero(Number.isFinite(p.danoCampeones) ? p.danoCampeones : null)}
                  />
                  <MedidorDano
                    etiqueta={t('equipos.danoRecibido')}
                    valor={tieneRecibido ? (p.danoRecibido as number) : null}
                    maximo={maximoRecibido}
                    ancho={recibido}
                    texto={numero(p.danoRecibido)}
                    recibido
                  />
                </span>

                <span
                  className="participante__centinelas"
                  role="group"
                  title={t('equipos.centinelasAyuda')}
                  aria-label={`${t('equipos.centinelasAyuda')}: ${textoCentinelas}`}
                >
                  <span aria-hidden="true">{textoCentinelas}</span>
                </span>

                <span className="participante__cs">
                  <span>
                    <span className="solo-lector">{t('detalle.cs')} </span>
                    {formatoNumero(p.cs, idioma)}
                  </span>
                  <span className="participante__cs-min">{t('equipos.csPorMin').replace('{valor}', csMin)}</span>
                </span>

                <span className="participante__items" role="group" aria-label={t('partida.items')}>
                  {Array.from({ length: SLOTS }, (_, slot) => (
                    <IconoRecurso key={slot} tipo="items" id={p.items?.[slot] ?? null} tamano={20} />
                  ))}
                </span>
              </li>
            )
          })}
        </ol>
      </div>
    </section>
  )
}

/** Barra de una métrica, proporcional al máximo de la Partida. Sin dato queda vacía y sin rol de medidor. */
function MedidorDano({
  etiqueta,
  valor,
  maximo,
  ancho,
  texto,
  recibido = false,
}: {
  etiqueta: string
  valor: number | null
  maximo: number
  ancho: number
  texto: string
  recibido?: boolean
}) {
  const nombre = etiqueta.replace('{valor}', texto)
  return (
    <span className={`participante__dano${recibido ? ' participante__dano--recibido' : ''}`}>
      <span className="participante__dano-valor" aria-hidden="true">
        {texto}
      </span>
      {valor === null ? (
        <span className="barra-dano" role="img" aria-label={nombre}>
          <span className="barra-dano__relleno" style={{ width: '0%' }} />
        </span>
      ) : (
        <span
          className="barra-dano"
          role="meter"
          aria-label={nombre}
          aria-valuemin={0}
          aria-valuemax={Math.max(maximo, valor, 1)}
          aria-valuenow={valor}
        >
          <span className="barra-dano__relleno" style={{ width: `${ancho}%` }} />
        </span>
      )}
    </span>
  )
}

/** "Oro II · 45 LP"; sin rango, "Nivel N"; sin ningún dato, un guion; mientras carga, un marcador. */
function RangoJugador({ participante: p, rangos }: { participante: Participante; rangos: EstadoRangos }) {
  const { t } = useIdioma()
  if (rangos.tipo === 'cargando')
    return (
      <span className="participante__rango participante__rango--cargando" aria-busy="true">
        <span aria-hidden="true">…</span>
        <span className="solo-lector">{t('equipos.rangoCargando')}</span>
      </span>
    )
  const rango: RangoParticipante | undefined = rangos.tipo === 'listo' && p.posicion != null ? rangos.rangos.get(p.posicion) : undefined
  const tier = claveDeTier(rango?.tier ?? null)
  if (rango && tier) {
    const partes = [`${t(tier.clave)}${tier.division && rango.division ? ` ${rango.division}` : ''}`]
    if (rango.lp != null) partes.push(t('rango.lp').replace('{lp}', String(rango.lp)))
    return <span className="participante__rango">{partes.join(' · ')}</span>
  }
  // Con la carga fallida no se mezclan datos: guion. "Nivel N" solo con respuesta y sin rango.
  const nivelInvocador = rangos.tipo === 'listo' ? (rango?.nivelInvocador ?? p.nivelInvocador) : null
  return (
    <span className="participante__rango participante__rango--suave">
      {nivelInvocador != null ? t('equipos.nivelInvocador').replace('{nivel}', String(nivelInvocador)) : SIN_DATO}
    </span>
  )
}

function NotaYPuesto({ participante: p }: { participante: Participante }) {
  const { t, idioma } = useIdioma()
  const puesto = p.puesto !== null && (
    <span className="calificacion__puesto">{t('partida.puesto').replace('{puesto}', String(p.puesto))}</span>
  )
  if (p.estado === 'EVALUADA' && p.nota !== null)
    return (
      <span className="calificacion">
        <span className={`calificacion__nota ${claseNivel(nivelDeNota(p.nota))}`}>
          <span className="solo-lector">{t('partida.nota')} </span>
          {formatoNota(p.nota, idioma)}
        </span>
        {puesto}
      </span>
    )
  if (p.estado === 'ABANDONO')
    return (
      <span className="calificacion">
        <span className="etiqueta etiqueta--peligro">{t('partida.abandono')}</span>
        {puesto}
      </span>
    )
  if (p.estado === 'PENDIENTE') return <span className="etiqueta">{t('partida.calculando')}</span>
  return <span className="etiqueta">{t('partida.sinNota')}</span>
}
