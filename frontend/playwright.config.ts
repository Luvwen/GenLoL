import { defineConfig } from '@playwright/test'

// Smoke contra un entorno desplegado: SMOKE_BASE_URL=https://<frontend-dev>.onrender.com npm run e2e
// Timeouts largos: la API en Render Free puede tardar ~1 min en despertar.
export default defineConfig({
  testDir: './e2e',
  retries: 1,
  timeout: 120_000,
  expect: { timeout: 60_000 },
  // Sin SMOKE_BASE_URL se prueba el build local (vite preview).
  webServer: process.env.SMOKE_BASE_URL
    ? undefined
    : { command: 'npm run build && npx vite preview --port 5173 --strictPort', url: 'http://localhost:5173', reuseExistingServer: true },
  use: {
    baseURL: process.env.SMOKE_BASE_URL ?? 'http://localhost:5173',
    // Los textos de los tests están en español; sin esto el navegador arranca en inglés.
    locale: 'es-AR',
  },
})
