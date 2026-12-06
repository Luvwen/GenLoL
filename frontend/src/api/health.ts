import { API_URL } from '../config'

export type ApiStatus = 'checking' | 'up' | 'down'

export async function fetchApiStatus(signal?: AbortSignal): Promise<ApiStatus> {
  try {
    const response = await fetch(`${API_URL}/health`, { signal })
    if (!response.ok) return 'down'
    const body = (await response.json()) as { status?: string }
    return body.status === 'UP' ? 'up' : 'down'
  } catch {
    return 'down'
  }
}
