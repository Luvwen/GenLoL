import { useEffect, useState } from 'react'
import { DEFAULT_RETRY_DELAYS_MS, fetchApiStatus, type ApiStatus } from './api/health'

const STATUS_LABEL: Record<ApiStatus, string> = {
  checking: 'Comprobando…',
  up: 'Conectada',
  down: 'Sin conexión',
}

type AppProps = {
  retryDelaysMs?: readonly number[]
}

export default function App({ retryDelaysMs = DEFAULT_RETRY_DELAYS_MS }: AppProps) {
  const [status, setStatus] = useState<ApiStatus>('checking')

  useEffect(() => {
    const controller = new AbortController()
    fetchApiStatus(controller.signal, retryDelaysMs).then((result) => {
      if (!controller.signal.aborted) setStatus(result)
    })
    return () => controller.abort()
  }, [retryDelaysMs])

  return (
    <main className="shell">
      <h1 className="brand">GenLoL</h1>
      <p className="tagline">Qué tan bien jugaste cada partida.</p>
      <p className="status" data-status={status} aria-live="polite">
        <span className="dot" aria-hidden="true" />
        API: <span data-testid="api-status">{STATUS_LABEL[status]}</span>
      </p>
    </main>
  )
}
