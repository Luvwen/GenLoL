import { useId } from 'react'
import type { Equipo, Participante } from '../api/partidas'
import { anchoDano } from '../detalle'
import { formatoNota, formatoNumero } from '../formato'
import { claseNivel, nivelDeNota } from '../niveles'
import type { Clave } from '../i18n/es'
import { useIdioma } from '../i18n/idioma'
import { RetratoCampeon } from './Campeon'
import { IconoRecurso } from './Recursos'

const SLOTS = 7
const OBJETIVOS = ['torres', 'inhibidores', 'dragones', 'heraldos', 'barones'] as const

/**
 * Un equipo del detalle v2 (KAN-49): resultado, kills totales y objetivos, y sus Participantes con
 * equipamiento, KDA, CS, barra de daño, visión, Nota y Puesto. Los duos llevan anillo y "D".
 */
export function EquipoPartida({
  equipo,
  participantes,
  maximoDano,
  elegido,
  nivel = 2,
  onElegir,
}: {
  equipo: Equipo
  participantes: Participante[]
  /** El mayor daño a campeones de la Partida: la barra es relativa a él. */
  maximoDano: number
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
  return (
    // En el historial es un grupo: con varias Partidas abiertas, las regiones repetirían su nombre.
    <section
      className={`equipo-partida equipo-partida--${color}`}
      role={nivel === 3 ? 'group' : undefined}
      aria-labelledby={idTitulo}
    >
      <header className="equipo-partida__cabecera">
        <Titulo id={idTitulo} className="equipo-partida__titulo">
          {t(color === 'azul' ? 'detalle.equipoAzul' : 'detalle.equipoRojo')}{' '}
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

      <ol className="equipo-partida__jugadores">
        {participantes.map((p, i) => {
          const actual = p === elegido
          const ancho = anchoDano(p.danoCampeones, maximoDano)
          return (
            <li key={i} className={`participante${actual ? ' participante--actual' : ''}${p.duo ? ' participante--duo' : ''}`}>
              <div className="participante__quien">
                <span className="participante__retrato">
                  <RetratoCampeon id={p.campeonId} tamano={32} />
                  {p.nivelCampeon != null && (
                    <span className="participante__nivel">
                      <span className="solo-lector">{t('partida.nivel')} </span>
                      {p.nivelCampeon}
                    </span>
                  )}
                </span>
                <span className="participante__nombre-bloque">
                  <button type="button" className="participante__nombre" aria-pressed={actual} onClick={() => onElegir(p)}>
                    {p.nombre}
                    <span className="participante__etiqueta">#{p.etiqueta}</span>
                  </button>
                  {p.duo && (
                    <span className="participante__duo">
                      <span aria-hidden="true">D</span>
                      <span className="solo-lector">{t('partida.duo')}</span>
                    </span>
                  )}
                </span>
              </div>

              <div className="participante__build">
                <span className="equipo-partida__pila">
                  <IconoRecurso tipo="hechizos" id={p.hechizo1} tamano={20} />
                  <IconoRecurso tipo="hechizos" id={p.hechizo2} tamano={20} />
                </span>
                <span className="equipo-partida__pila">
                  <IconoRecurso tipo="runas" id={p.runaPrincipal} tamano={20} />
                  <IconoRecurso tipo="runas" id={p.estiloSecundario} tamano={20} />
                </span>
                <span className="participante__items" role="group" aria-label={t('partida.items')}>
                  {Array.from({ length: SLOTS }, (_, slot) => (
                    <IconoRecurso key={slot} tipo="items" id={p.items?.[slot] ?? null} tamano={20} />
                  ))}
                </span>
              </div>

              <dl className="participante__metricas">
                <div className="participante__metrica participante__metrica--kda">
                  <dt>{t('partida.kda')}</dt>
                  <dd>
                    {p.asesinatos}/{p.muertes}/{p.asistencias}
                  </dd>
                </div>
                <div className="participante__metrica">
                  <dt>{t('detalle.cs')}</dt>
                  <dd>{formatoNumero(p.cs, idioma)}</dd>
                </div>
                <div className="participante__metrica participante__metrica--dano">
                  <dt>{t('partida.dano')}</dt>
                  <dd>
                    {formatoNumero(p.danoCampeones, idioma)}
                    {/* La barra es decorativa: el número de al lado es su alternativa textual. Ancho
                        acotado a 0-100 y por CSSOM (style-src 'self' lo permite). */}
                    <span className="barra-dano" aria-hidden="true">
                      <span className="barra-dano__relleno" style={{ width: `${ancho}%` }} />
                    </span>
                  </dd>
                </div>
                <div className="participante__metrica">
                  <dt>{t('detalle.vision')}</dt>
                  <dd>{formatoNumero(p.puntajeVision, idioma)}</dd>
                </div>
              </dl>

              <div className="participante__nota">
                <NotaYPuesto participante={p} />
              </div>
            </li>
          )
        })}
      </ol>
    </section>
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
