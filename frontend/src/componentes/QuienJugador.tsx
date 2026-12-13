import type { Participante } from '../api/partidas'
import { RetratoCampeon } from './Campeon'

/** Retrato y Riot ID de un Participante, como título de su tarjeta (Nota y rasgos, Build). */
export function QuienJugador({ participante: p, id, nivel }: { participante: Participante; id: string; nivel: 2 | 3 }) {
  const Titulo = `h${nivel}` as const
  return (
    <div className="jugador__quien">
      {/* El retrato va fuera del título: el nombre de la región sigue siendo solo el Riot ID. */}
      <RetratoCampeon id={p.campeonId} tamano={32} />
      <Titulo id={id} className="jugador__nombre">
        {p.nombre}
        <span className="perfil__etiqueta">#{p.etiqueta}</span>
      </Titulo>
    </div>
  )
}
