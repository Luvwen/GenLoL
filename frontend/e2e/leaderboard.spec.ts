import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'

test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

const jugador = (rank: number) => ({
  rank,
  nombreJuego: `Jugador${rank}`,
  etiqueta: 'LAS',
  iconoId: null,
  region: 'la2',
  tier: 'MASTER',
  ligaPuntos: 600 - rank,
  solo: { tier: 'MASTER', ligaPuntos: 600 - rank, victorias: 100, derrotas: 80, winrate: 56 },
  flex: null,
  roles: rank === 1 ? ['MIDDLE', 'UTILITY'] : [],
  campeones: rank === 1 ? ['103', '266'] : [],
})

const CATALOGO = {
  data: {
    Ahri: { key: '103', id: 'Ahri', name: 'Ahri' },
    Aatrox: { key: '266', id: 'Aatrox', name: 'Aatrox' },
  },
}

// PNG de 1x1: nada sale a la red real.
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64')

async function simularApi(page: Page, pedidos: URL[]) {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => {
    const url = r.request().url()
    if (url.endsWith('versions.json')) return r.fulfill({ json: ['26.23.1'] })
    if (url.endsWith('champion.json')) return r.fulfill({ json: CATALOGO })
    return r.fulfill({ status: 200, contentType: 'image/png', body: PNG })
  })
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  await page.route('**/leaderboard?**', (r) => {
    // La navegación a /leaderboard?rol=… también coincide con el patrón: solo se intercepta la API.
    if (r.request().resourceType() === 'document') return r.fallback()
    const url = new URL(r.request().url())
    pedidos.push(url)
    const pagina = Number(url.searchParams.get('pagina') ?? '0')
    return r.fulfill({
      json: {
        cola: url.searchParams.get('cola'),
        region: url.searchParams.get('region'),
        pagina,
        tamano: 100,
        total: 150,
        totalPaginas: 2,
        actualizadoEn: '2026-12-01T20:00:00Z',
        jugadores: pagina === 0 ? [jugador(1), jugador(2)] : [jugador(101)],
      },
    })
  })
}

test('leaderboard: muestra filas, cambia a Flex y pagina', async ({ page }) => {
  const pedidos: URL[] = []
  await simularApi(page, pedidos)
  await page.goto('/leaderboard')
  await expect(page.getByRole('heading', { level: 1, name: 'Leaderboard' })).toBeVisible()
  await expect(page.getByText('Jugador1#LAS')).toBeVisible()
  await expect(page.getByText('Jugador2#LAS')).toBeVisible()

  await page.getByRole('radio', { name: 'Flex' }).check({ force: true })
  await expect.poll(() => pedidos.at(-1)?.searchParams.get('cola')).toBe('flex')

  await page.getByRole('button', { name: 'Siguiente' }).click()
  await expect(page.getByRole('cell', { name: '101', exact: true })).toBeVisible()
  expect(pedidos.at(-1)?.searchParams.get('pagina')).toBe('1')
})

test('leaderboard: columnas con íconos, filtros de rol y campeón en la URL y aviso parcial', async ({ page }) => {
  const pedidos: URL[] = []
  await simularApi(page, pedidos)
  await page.goto('/leaderboard')
  const fila = page.getByRole('row').nth(1)
  await expect(fila.getByRole('img', { name: 'Mid' })).toBeVisible()
  await expect(fila.getByRole('img', { name: 'Soporte' })).toBeVisible()
  await expect(fila.getByRole('img', { name: 'Ahri' })).toBeVisible()
  // Sin filtros no hay aviso visible ni caja vacía (las regiones vivas son solo-lector).
  await expect(page.locator('.leaderboard__parcial')).toHaveCount(0)

  await page.getByRole('combobox', { name: 'Rol' }).selectOption('MIDDLE')
  await expect(page).toHaveURL(/rol=MIDDLE/)
  await expect.poll(() => pedidos.at(-1)?.searchParams.get('rol')).toBe('MIDDLE')
  await expect(page.locator('.leaderboard__parcial')).toBeVisible()
  await expect(page.locator('.leaderboard__parcial')).toContainText('Solo aparecen los jugadores con partidas analizadas')

  await page.getByRole('combobox', { name: 'Campeón' }).click()
  await page.getByRole('option', { name: 'Ahri' }).click()
  await expect(page).toHaveURL(/campeon=103/)
  await expect.poll(() => pedidos.at(-1)?.searchParams.get('campeon')).toBe('103')
  expect(pedidos.at(-1)?.searchParams.get('pagina')).toBe('0')

  await page.getByRole('combobox', { name: 'Rol' }).selectOption('')
  await expect(page).not.toHaveURL(/rol=/)
  await expect(page).toHaveURL(/campeon=103/)
})

test('leaderboard: valores inválidos en la URL se ignoran', async ({ page }) => {
  const pedidos: URL[] = []
  await simularApi(page, pedidos)
  await page.goto('/leaderboard?rol=%3Cscript%3E&campeon=999999')
  await expect(page.getByText('Jugador1#LAS')).toBeVisible()
  await expect(page.locator('.leaderboard__parcial')).toHaveCount(0)
  // El rol inválido nunca se envía; el campeón se conserva solo mientras el catálogo carga y luego se descarta.
  expect(pedidos.every((u) => !u.searchParams.has('rol'))).toBe(true)
  await expect.poll(() => pedidos.at(-1)?.searchParams.has('campeon')).toBe(false)
})

for (const idioma of ['es', 'en']) {
  test(`leaderboard con filtros activos: sin violaciones de axe en ${idioma}`, async ({ page }) => {
    await page.addInitScript((i) => localStorage.setItem('genlol.idioma', i), idioma)
    await simularApi(page, [])
    await page.goto('/leaderboard?rol=MIDDLE&campeon=103')
    await expect(page.getByText('Jugador1#LAS')).toBeVisible()
    await expect(page.getByRole('row').nth(1).getByRole('img').first()).toBeVisible()
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
  })
}

for (const ancho of [360, 1440]) {
  test(`leaderboard a ${ancho}px: sin violaciones de axe, sin desborde y filtros habilitados`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await simularApi(page, [])
    await page.goto('/leaderboard')
    await expect(page.getByText('Jugador1#LAS')).toBeVisible()
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde).toBeLessThanOrEqual(0)
    await expect(page.getByRole('combobox', { name: 'Rol' })).toBeEnabled()
    await expect(page.getByRole('combobox', { name: 'Campeón' })).toBeEnabled()
  })
}
