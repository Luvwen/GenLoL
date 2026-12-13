import { useEffect, useId, useRef } from 'react'
import type { Equipo, Participante } from '../api/partidas'
import { useIdioma } from '../i18n/idioma'
import { RetratoCampeon } from './Campeon'

/**
 * Los personajes de la Partida en una línea, agrupados por equipo (KAN-70). Elige de quién se ven la
 * Build o la Nota y rasgos. Si no entran, se desplaza la lista y no la página.
 */
export function SelectorPersonaje({
  equipos,
  participantes,
  elegido,
  onElegir,
}: {
  equipos: readonly Equipo[]
  participantes: readonly Participante[]
  elegido: Participante
  onElegir: (p: Participante) => void
}) {
  const { t } = useIdioma()
  const id = useId()
  const lista = useRef<HTMLDivElement>(null)

  // Al abrir, el elegido queda a la vista aunque sea del segundo equipo. Solo mueve la lista.
  useEffect(() => {
    const caja = lista.current
    const boton = caja?.querySelector<HTMLElement>('[aria-pressed="true"]')
    if (caja && boton) caja.scrollLeft = boton.offsetLeft - (caja.clientWidth - boton.offsetWidth) / 2
  }, [])

  return (
    <div ref={lista} className="personajes">
      {equipos.map(({ equipo }) => {
        const color = equipo === 100 ? 'azul' : 'rojo'
        return (
          <div key={equipo} role="group" aria-labelledby={`${id}-${equipo}`} className={`personajes__equipo personajes__equipo--${color}`}>
            <span id={`${id}-${equipo}`} className="personajes__titulo">
              {t(color === 'azul' ? 'detalle.equipoAzul' : 'detalle.equipoRojo')}
            </span>
            <div className="personajes__lista">
              {participantes.map((p, i) =>
                p.equipo === equipo ? (
                  <button key={i} type="button" className="personajes__boton" aria-pressed={p === elegido} onClick={() => onElegir(p)}>
                    <RetratoCampeon id={p.campeonId} tamano={32} detalle={`${p.nombre}#${p.etiqueta}`} />
                  </button>
                ) : null,
              )}
            </div>
          </div>
        )
      })}
    </div>
  )
}
