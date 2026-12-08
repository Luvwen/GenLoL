import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach, beforeEach } from 'vitest'

// Cada test arranca en español y sin nada guardado.
beforeEach(() => {
  localStorage.clear()
  localStorage.setItem('genlol.idioma', 'es')
})

afterEach(() => {
  cleanup()
})
