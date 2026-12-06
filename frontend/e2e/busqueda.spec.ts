import { expect, test, type Page } from '@playwright/test'

// La API se simula: estos E2E prueban el flujo de la pantalla, no el backend (para eso está el smoke).
test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

async function simularApi(page: Page, estado: number, cuerpo: unknown) {
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  await page.route('**/perfiles/**', (r) =>
    r.fulfill({ status: estado, contentType: 'application/problem+json', body: JSON.stringify(cuerpo) }),
  )
}

async function buscar(page: Page, riotId: string) {
  await page.goto('/')
  await page.getByLabel('Riot ID').fill(riotId)
  await page.getByLabel('Región').selectOption('la2')
  await page.getByRole('button', { name: 'Buscar' }).click()
}

test('una búsqueda exitosa lleva al Perfil', async ({ page }) => {
  await simularApi(page, 200, {
    nombre: 'Jugador Uno',
    etiqueta: 'LAS',
    region: 'la2',
    ultimaActualizacion: null,
    proximaActualizacion: null,
    historial: { items: [], pagina: 0, tamano: 20, hayMas: false },
  })

  await buscar(page, 'Jugador Uno#LAS')

  await expect(page).toHaveURL(/\/perfil\/la2\/Jugador%20Uno-LAS$/)
  await expect(page.getByRole('heading', { name: 'Jugador Uno#LAS' })).toBeVisible()
})

test('un Riot ID inexistente muestra no encontrado', async ({ page }) => {
  await simularApi(page, 404, { status: 404, codigo: 'PERFIL_NO_ENCONTRADO' })

  await buscar(page, 'Nadie Nunca#XYZ')

  await expect(page.getByRole('alert')).toHaveText(/No encontramos ese Riot ID/)
  await expect(page).toHaveURL(/\/$/)
})

test('un error de la API muestra el error y deja reintentar', async ({ page }) => {
  await simularApi(page, 502, { status: 502, codigo: 'RIOT_NO_DISPONIBLE' })

  await buscar(page, 'Jugador Uno#LAS')

  await expect(page.getByRole('alert')).toContainText('No pudimos completar la búsqueda')
  await expect(page.getByRole('button', { name: 'Reintentar' })).toBeVisible()
})
