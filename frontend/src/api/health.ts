import { API_URL } from '../config'

export type ApiStatus = 'checking' | 'up' | 'down'

// Reintentos con espera creciente: cubren el arranque en frío de Render Free (~1 min).
export const DEFAULT_RETRY_DELAYS_MS = [3_000, 6_000, 12_000, 24_000]

async function checkOnce(signal?: AbortSignal): Promise<ApiStatus> {
  try {
    const response = await fetch(`${API_URL}/health`, { signal })
    if (!response.ok) return 'down'
    const body = (await response.json()) as { status?: string }
    return body.status === 'UP' ? 'up' : 'down'
  } catch {
    return 'down'
  }
}

function wait(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    const timer = setTimeout(resolve, ms)
    signal?.addEventListener('abort', () => {
      clearTimeout(timer)
      resolve()
    })
  })
}

export async function fetchApiStatus(
  signal?: AbortSignal,
  retryDelaysMs: readonly number[] = DEFAULT_RETRY_DELAYS_MS,
): Promise<ApiStatus> {
  let status = await checkOnce(signal)
  for (const delay of retryDelaysMs) {
    if (status === 'up' || signal?.aborted) break
    await wait(delay, signal)
    status = await checkOnce(signal)
  }
  return status
}
