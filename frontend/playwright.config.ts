import { defineConfig } from '@playwright/test'

// Smoke contra un entorno desplegado: SMOKE_BASE_URL=https://<frontend-dev>.onrender.com npm run e2e
export default defineConfig({
  testDir: './e2e',
  retries: 1,
  use: {
    baseURL: process.env.SMOKE_BASE_URL ?? 'http://localhost:5173',
  },
})
