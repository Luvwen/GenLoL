import type { Equipo, Participante } from '../api/partidas'
import { formatoNumero } from '../formato'
import { useIdioma } from '../i18n/idioma'

/** 52300 -> "52,3k" según el idioma. */
export const formatoOro = (oro: number, idioma: Parameters<typeof formatoNumero>[1]) =>
  `${formatoNumero(oro / 1000, idioma, 1)}k`

const colorDe = (e: Equipo) => (e.equipo === 100 ? 'azul' : 'rojo')

/**
 * Barra entre los dos equipos (KAN-80): kills y oro totales, con el equipo de arriba a la izquierda y el de
 * abajo a la derecha. Cada fila es legible como texto aunque la barra sea solo visual.
 */
export function TotalesEquipos({ arriba, abajo, participantes }: { arriba: Equipo; abajo: Equipo; participantes: Participante[] }) {
  const { t, idioma } = useIdioma()
  const oroDe = (e: Equipo) => participantes.filter((p) => p.equipo === e.equipo).reduce((suma, p) => suma + (Number.isFinite(p.oro) ? p.oro : 0), 0)
  const filas = [
    { clave: 'kills', nombre: t('detalle.kills'), a: arriba.asesinatos, b: abajo.asesinatos, texto: (n: number) => formatoNumero(n, idioma) },
    { clave: 'oro', nombre: t('equipos.oro'), a: oroDe(arriba), b: oroDe(abajo), texto: (n: number) => formatoOro(n, idioma) },
  ]
  return (
    <div className="totales-equipos" role="group" aria-label={t('equipos.totales')}>
      {filas.map((f) => {
        const total = f.a + f.b
        const parte = total > 0 ? Math.min(100, Math.max(0, (f.a / total) * 100)) : 50
        const azul = colorDe(arriba) === 'azul' ? f.a : f.b
        const rojo = colorDe(arriba) === 'azul' ? f.b : f.a
        const etiqueta = t('equipos.totalFila')
          .replace('{metrica}', f.nombre)
          .replace('{azul}', f.texto(azul))
          .replace('{rojo}', f.texto(rojo))
        return (
          <div key={f.clave} className="totales-equipos__fila" role="group" aria-label={etiqueta}>
            <span className={`totales-equipos__valor totales-equipos__valor--${colorDe(arriba)}`}>{f.texto(f.a)}</span>
            <span className="totales-equipos__centro">
              <span className="totales-equipos__nombre">{f.nombre}</span>
              <span className={`totales-equipos__barra totales-equipos__barra--${colorDe(abajo)}`} aria-hidden="true">
                <span className={`totales-equipos__relleno totales-equipos__relleno--${colorDe(arriba)}`} style={{ width: `${parte}%` }} />
              </span>
            </span>
            <span className={`totales-equipos__valor totales-equipos__valor--${colorDe(abajo)}`}>{f.texto(f.b)}</span>
          </div>
        )
      })}
    </div>
  )
}
