import { useEffect, useState } from 'react'
import { DEFAULT_RETRY_DELAYS_MS, fetchApiStatus, type ApiStatus } from '../api/health'
import { useIdioma } from '../i18n/idioma'

/** Indicador discreto de si la API responde (en Render Free puede tardar en despertar). */
export function EstadoApi({ retryDelaysMs = DEFAULT_RETRY_DELAYS_MS }: { retryDelaysMs?: readonly number[] }) {
  const { t } = useIdioma()
  const [estado, setEstado] = useState<ApiStatus>('checking')

  useEffect(() => {
    const controller = new AbortController()
    fetchApiStatus(controller.signal, retryDelaysMs).then((resultado) => {
      if (!controller.signal.aborted) setEstado(resultado)
    })
    return () => controller.abort()
  }, [retryDelaysMs])

  const texto = { checking: t('api.comprobando'), up: t('api.conectada'), down: t('api.sinConexion') }[estado]
  return (
    <p className="estado-api" data-status={estado} aria-live="polite">
      <span className="estado-api__punto" aria-hidden="true" />
      {t('api.estado')}: <span data-testid="api-status">{texto}</span>
    </p>
  )
}
