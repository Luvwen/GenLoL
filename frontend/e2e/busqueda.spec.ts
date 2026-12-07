import { expect, test, type Page, type Request } from '@playwright/test'

// La API se simula: estos E2E prueban el flujo de la pantalla, no el backend (para eso está el smoke).
test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

async function simularApi(page: Page, estado: number, cuerpo: unknown) {
  // Data Dragon se corta: el E2E no depende de la red externa (queda "Campeón {id}").
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => r.abort())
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

const PERFIL = {
  nombre: 'Jugador Uno',
  etiqueta: 'LAS',
  region: 'la2',
  ultimaActualizacion: null,
  proximaActualizacion: null,
  historial: { items: [], pagina: 0, tamano: 20, hayMas: false },
}

test('una búsqueda exitosa lleva al Perfil', async ({ page }) => {
  await simularApi(page, 200, PERFIL)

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

test('un error de la API muestra el error y al reintentar llega al Perfil', async ({ page }) => {
  let pedidos = 0
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  await page.route('**/perfiles/**', (r) =>
    ++pedidos === 1
      ? r.fulfill({ status: 502, contentType: 'application/problem+json', body: JSON.stringify({ codigo: 'RIOT_NO_DISPONIBLE' }) })
      : r.fulfill({ json: PERFIL }),
  )

  await buscar(page, 'Jugador Uno#LAS')
  await expect(page.getByRole('alert')).toContainText('No pudimos completar la búsqueda')
  // Reintentar queda deshabilitado durante el intervalo mínimo; Playwright espera a que se habilite.
  await page.getByRole('button', { name: 'Reintentar' }).click()

  await expect(page).toHaveURL(/\/perfil\/la2\/Jugador%20Uno-LAS$/)
})

test('una búsqueda exitosa aparece en recientes al volver al inicio y lleva al Perfil', async ({ page }) => {
  await simularApi(page, 200, PERFIL)
  const pedidosConRecientes: string[] = []
  page.on('request', (r) => {
    const pedido = decodeURIComponent(r.url() + (r.postData() ?? ''))
    if (pedido.includes('genlol.recientes')) pedidosConRecientes.push(r.url())
  })

  await buscar(page, 'Jugador Uno#LAS')
  await expect(page).toHaveURL(/\/perfil\/la2\/Jugador%20Uno-LAS$/)
  // El Perfil pide sus datos al cargar: se espera a que termine para no confundir ese pedido.
  await expect(page.getByRole('heading', { name: 'Jugador Uno#LAS' })).toBeVisible()
  await page.goBack()
  // De vuelta en el inicio, ningún pedido lleva el Riot ID guardado: la lista sale solo del navegador.
  const conRiotId = (r: Request) => {
    if (decodeURIComponent(r.url() + (r.postData() ?? '')).includes('Jugador Uno')) pedidosConRecientes.push(r.url())
  }
  page.on('request', conRiotId)

  const recientes = page.getByRole('region', { name: 'Búsquedas recientes' })
  await expect(recientes.getByRole('link', { name: /Jugador Uno#LAS/ })).toBeVisible()
  // El clic pide el Perfil con su Riot ID, como cualquier búsqueda: se deja de mirar antes.
  page.off('request', conRiotId)
  await recientes.getByRole('link', { name: /Jugador Uno#LAS/ }).click()
  await expect(page).toHaveURL(/\/perfil\/la2\/Jugador%20Uno-LAS$/)
  expect(pedidosConRecientes).toEqual([])
})
