import { useIdioma } from '../i18n/idioma'
import { Boton } from './Boton'

type Props = { pagina: number; totalPaginas: number; onCambio: (pagina: number) => void }

/** Anterior / siguiente con "Página X de Y"; pagina es base 0. */
export function PaginacionLeaderboard({ pagina, totalPaginas, onCambio }: Props) {
  const { t } = useIdioma()
  return (
    <nav className="paginacion-leaderboard" aria-label={t('leaderboard.paginacion')}>
      <Boton variante="secundario" disabled={pagina <= 0} onClick={() => onCambio(pagina - 1)}>
        {t('leaderboard.anterior')}
      </Boton>
      <span className="paginacion-leaderboard__estado" aria-live="polite">
        {t('leaderboard.pagina')
          .replace('{actual}', String(pagina + 1))
          .replace('{total}', String(Math.max(totalPaginas, 1)))}
      </span>
      <Boton variante="secundario" disabled={pagina + 1 >= totalPaginas} onClick={() => onCambio(pagina + 1)}>
        {t('leaderboard.siguiente')}
      </Boton>
    </nav>
  )
}
