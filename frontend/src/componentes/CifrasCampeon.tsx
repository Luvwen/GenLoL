import { formatoNumero } from '../formato'
import { useIdioma } from '../i18n/idioma'
import { claseNivel, nivelDeWinrate } from '../niveles'

/** Desde cuántas partidas la muestra deja de ser chica (KAN-110). */
const MUESTRA_SUFICIENTE = 20

/** Winrate con 1 decimal y el color de su nivel. */
export function Winrate({ valor, className }: { valor: number; className?: string }) {
  const { idioma } = useIdioma()
  return <span className={[className, claseNivel(nivelDeWinrate(valor))].filter(Boolean).join(' ')}>{formatoNumero(valor, idioma, 1)}%</span>
}

export function MuestraChica({ partidas }: { partidas: number }) {
  const { t } = useIdioma()
  if (partidas < 1 || partidas >= MUESTRA_SUFICIENTE) return null
  return <span className="muestra-chica">{t('campeon.muestraChica')}</span>
}

/** "1 partida" o "n partidas". */
export function useTextoPartidas() {
  const { t, idioma } = useIdioma()
  return (n: number) => (n === 1 ? t('campeones.partidaUna') : t('campeones.partidas').replace('{n}', formatoNumero(n, idioma)))
}
