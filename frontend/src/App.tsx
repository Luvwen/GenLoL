import { useEffect, useState } from 'react'
import { fetchApiStatus, type ApiStatus } from './api/health'

const STATUS_LABEL: Record<ApiStatus, string> = {
  checking: 'Comprobando…',
  up: 'Conectada',
  down: 'Sin conexión',
}

export default function App() {
  const [status, setStatus] = useState<ApiStatus>('checking')

  useEffect(() => {
    const controller = new AbortController()
    fetchApiStatus(controller.signal).then((result) => {
      if (!controller.signal.aborted) setStatus(result)
    })
    return () => controller.abort()
  }, [])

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
