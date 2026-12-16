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
  roles: [],
  campeones: [],
})

async function simularApi(page: Page, pedidos: URL[]) {
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => r.abort())
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  await page.route('**/leaderboard?**', (r) => {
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

for (const ancho of [360, 1440]) {
  test(`leaderboard a ${ancho}px: sin violaciones de axe, sin desborde y filtros deshabilitados`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await simularApi(page, [])
    await page.goto('/leaderboard')
    await expect(page.getByText('Jugador1#LAS')).toBeVisible()
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    expect(desborde).toBeLessThanOrEqual(0)
    await expect(page.getByRole('combobox', { name: 'Rol' })).toHaveAttribute('aria-disabled', 'true')
    await expect(page.getByRole('combobox', { name: 'Campeón' })).toHaveAttribute('aria-disabled', 'true')
  })
}
