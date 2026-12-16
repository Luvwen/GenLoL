import { useIdioma } from '../i18n/idioma'

/** Marcador de posición: KAN-92 lo reemplaza por el leaderboard real. */
export function Leaderboard() {
  const { t } = useIdioma()
  return (
    <div className="pagina-centrada">
      <h1>{t('nav.leaderboard')}</h1>
      <p>{t('leaderboard.proximamente')}</p>
    </div>
  )
}
