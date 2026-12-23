import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'
import { estadisticas, simularCampeon } from './datosCampeon'

test.skip(!!process.env.SMOKE_BASE_URL, 'solo contra el build local')

const panel = (page: Page, nombre: string) => page.getByRole('region', { name: nombre, exact: true })
const desborde = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)

test('campeón: de la grilla a sus estadísticas, cambiar filtros, recargar y Atrás', async ({ page }) => {
  const consultas = await simularCampeon(page)
  await page.goto('/campeones')
  await page.getByRole('link', { name: 'Ahri' }).click()
  await expect(page).toHaveURL(/\/campeones\/103$/)
  await expect(page.getByRole('heading', { level: 1, name: 'Ahri' })).toBeVisible()
  await expect(panel(page, 'Runas')).toContainText('618 de 1102 partidas')
  await expect(page.getByRole('radio', { name: 'Mid' })).toBeChecked()

  await page.getByRole('combobox', { name: 'Rango' }).selectOption('GOLD')
  await page.getByRole('combobox', { name: 'Servidor' }).selectOption('la2')
  // El radio está invisible sobre su ícono: se hace clic en la opción.
  await page.locator('.filtros-campeon__rol[title="Top"]').click()
  await expect(page).toHaveURL(/\/campeones\/103\?tier=GOLD&region=la2&rol=TOP$/)
  await expect.poll(() => consultas.at(-1)).toBe('rol=TOP&tier=GOLD&region=la2')

  await page.reload()
  await expect(page.getByRole('combobox', { name: 'Rango' })).toHaveValue('GOLD')
  await expect(page.getByRole('combobox', { name: 'Servidor' })).toHaveValue('la2')
  await expect(page.getByRole('radio', { name: 'Top' })).toBeChecked()

  await page.goBack()
  await expect(page).toHaveURL(/\?tier=GOLD&region=la2$/)
  await expect(page.getByRole('radio', { name: 'Mid' })).toBeChecked()
  await page.goBack()
  await page.goBack()
  await expect(page).toHaveURL(/\/campeones\/103$/)
  await expect(page.getByRole('combobox', { name: 'Rango' })).toHaveValue('')
  await page.goBack()
  await expect(page).toHaveURL(/\/campeones$/)
})

test('campeón: cambiar un filtro no salta arriba', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 700 })
  await simularCampeon(page)
  await page.goto('/campeones/103')
  await expect(panel(page, 'Runas')).toBeVisible()
  await page.evaluate(() => window.scrollTo(0, 120))
  await page.getByRole('combobox', { name: 'Rango' }).selectOption('GOLD')
  await expect(panel(page, 'Runas')).toBeVisible()
  expect(await page.evaluate(() => window.scrollY)).toBe(120)
})

test('campeón: combinación sin datos, error y reintento', async ({ page }) => {
  await simularCampeon(page)
  await page.goto('/campeones/103?tier=IRON')
  await expect(page.getByText('Sin partidas con estos filtros.')).toHaveCount(8)
  await expect(page.locator('.ficha-campeon__bloques')).not.toContainText('%')

  let caida = true
  await page.route('**/campeones/*/estadisticas**', (r) => (caida ? r.fulfill({ status: 500, json: {} }) : r.fallback()))
  await page.getByRole('combobox', { name: 'Rango' }).selectOption('GOLD')
  await expect(page.getByRole('alert')).toContainText('Algo salió mal')
  caida = false
  await page.getByRole('button', { name: 'Reintentar' }).click()
  await expect(panel(page, 'Runas')).toContainText('618 de 1102 partidas')
})

for (const ancho of [360, 390, 1440]) {
  test(`campeón a ${ancho}px: sin desborde de la página`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 844 })
    await simularCampeon(page)
    await page.goto('/campeones/103?rol=MIDDLE&tier=GOLD&region=la2')
    await expect(panel(page, 'Runas')).toBeVisible()
    await expect(panel(page, 'Habilidades').locator('img').first()).toBeVisible()
    expect(await desborde(page)).toBeLessThanOrEqual(0)
  })
}

/** Cajas de los elementos, para comprobar que no se pisan. */
const cajas = (page: Page, selector: string) =>
  page.locator(selector).evaluateAll((es) => es.map((e) => e.getBoundingClientRect()).map(({ left, right, top, bottom }) => ({ left, right, top, bottom })))

for (const ancho of [360, 390, 768, 900, 1280]) {
  test(`campeón a ${ancho}px: runas sin pisarse, cifras enteras y texto fuera del arte`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: 900 })
    await simularCampeon(page)
    // Muestra chica y filtros con nombre largo: el caso más ancho de la cabecera.
    await page.route('**/campeones/*/estadisticas**', async (r) => {
      const cuerpo = estadisticas(new URL(r.request().url()).searchParams)
      await r.fulfill({ json: { ...cuerpo, partidas: 14, victorias: 6, winrate: 42.9, partidasMuestra: 9 } })
    })
    await page.goto('/campeones/103?rol=UTILITY&tier=GRANDMASTER&region=la2')
    await expect(panel(page, 'Runas').getByRole('img', { name: 'Runa 8112' })).toBeVisible()

    // La rama principal del mock tiene cuatro piedras clave. Cada anillo sobresale 3 px del ícono.
    const iconos = await cajas(page, '.ficha-rama .icono')
    expect(iconos.length).toBeGreaterThan(20)
    for (const [i, a] of iconos.entries()) {
      for (const b of iconos.slice(i + 1)) {
        const pisa = a.left < b.right + 3 && b.left < a.right + 3 && a.top < b.bottom && b.top < a.bottom
        expect(pisa, JSON.stringify([a, b])).toBe(false)
      }
    }

    const [cabecera] = await cajas(page, '.ficha-campeon__cabecera')
    const cifras = await cajas(page, '.ficha-campeon__cifra dt, .ficha-campeon__cifra dd')
    expect(cifras).toHaveLength(8)
    for (const c of cifras) {
      expect(c.left).toBeGreaterThanOrEqual(cabecera.left)
      expect(c.right).toBeLessThanOrEqual(cabecera.right)
    }

    // Angosta, el arte va detrás de todo pero casi transparente; ancha, a la derecha del texto.
    const arte = page.locator('.ficha-campeon__arte')
    const opacidad = Number(await arte.evaluate((e) => getComputedStyle(e).opacity))
    if (opacidad > 0.12) {
      const [{ left }] = await cajas(page, '.ficha-campeon__arte')
      for (const c of await cajas(page, '.ficha-campeon__nombre, .ficha-campeon__contexto')) expect(c.right).toBeLessThanOrEqual(left)
    }
  })
}

for (const idioma of ['es', 'en']) {
  for (const ancho of [360, 1440]) {
    test(`campeón en ${idioma} a ${ancho}px: categoría, pick rate y ban rate enteros`, async ({ page }) => {
      const es = idioma === 'es'
      await page.addInitScript((i) => localStorage.setItem('genlol.idioma', i), idioma)
      await page.setViewportSize({ width: ancho, height: 900 })
      await simularCampeon(page)
      await page.goto('/campeones/103')
      const medidas = page.locator('.ficha-medidas__medida')
      await expect(medidas).toHaveCount(3)
      await expect(medidas).toContainText([es ? 'S84,6 puntos' : 'S84.6 points', es ? '11,8%' : '11.8%', es ? '23,4%' : '23.4%'])
      await expect(page.getByText(es ? /no representan a todo el juego/ : /do not represent the whole game/)).toBeVisible()

      // La explicación se abre con el teclado.
      await page.getByText(es ? 'Cómo se calcula la categoría' : 'How the grade is calculated').focus()
      await page.keyboard.press('Enter')
      await expect(page.getByText(es ? /^S: 80 puntos/ : /^S: 80 points/)).toBeVisible()

      const [caja] = await cajas(page, '.ficha-medidas')
      for (const c of await cajas(page, '.ficha-medidas dt, .ficha-medidas dd, .ficha-medidas p, .ficha-medidas summary')) {
        expect(c.left).toBeGreaterThanOrEqual(caja.left)
        expect(c.right).toBeLessThanOrEqual(caja.right)
      }
      const cortados = await page
        .locator('.ficha-medidas *')
        .evaluateAll((es) => es.filter((e) => e.clientWidth > 0 && e.scrollWidth > e.clientWidth + 1).map((e) => e.className))
      expect(cortados).toEqual([])
      expect(await desborde(page)).toBeLessThanOrEqual(0)
      expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
    })

    test(`campeón en ${idioma} a ${ancho}px: los tres cores enteros y sin pisarse`, async ({ page }) => {
      await page.addInitScript((i) => localStorage.setItem('genlol.idioma', i), idioma)
      await page.setViewportSize({ width: ancho, height: 900 })
      await simularCampeon(page)
      await page.goto('/campeones/103')
      const objetos = panel(page, idioma === 'es' ? 'Objetos' : 'Items')
      await expect(objetos.locator('.ficha-cores .ficha-objetos__lista .icono')).toHaveCount(9)
      await expect(objetos.locator('.ficha-cores__core')).toContainText(idioma === 'es' ? ['214 de 903 partidas', '131 de 903 partidas', '17 de 903 partidas'] : ['214 of 903 games', '131 of 903 games', '17 of 903 games'])
      const [{ left, right }] = await cajas(page, '.ficha-panel--objetos')
      // Íconos, flechas y cifras de cada core, y los renglones entre sí.
      const partes = await cajas(page, '.ficha-cores .ficha-objetos__lista .icono, .ficha-cores .ficha-objetos__lista .ficha-objetos__flecha, .ficha-cores .ficha-resumen, .ficha-caminos')
      expect(partes).toHaveLength(21)
      for (const [i, a] of partes.entries()) {
        expect(a.left).toBeGreaterThanOrEqual(left)
        expect(a.right).toBeLessThanOrEqual(right)
        for (const b of partes.slice(i + 1)) {
          const pisa = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom
          expect(pisa, JSON.stringify([a, b])).toBe(false)
        }
      }
      expect(await desborde(page)).toBeLessThanOrEqual(0)
    })

    test(`campeón en ${idioma} a ${ancho}px: el camino de compra de cada objeto`, async ({ page }) => {
      const es = idioma === 'es'
      await page.addInitScript((i) => localStorage.setItem('genlol.idioma', i), idioma)
      await page.setViewportSize({ width: ancho, height: 900 })
      await simularCampeon(page)
      await page.goto('/campeones/103')
      const caminos = page.locator('.ficha-caminos__camino')
      await expect(caminos).toHaveCount(9)
      await expect(caminos.first().getByRole('img')).toHaveCount(9)
      expect(await caminos.first().getByRole('img').evaluateAll((is) => is.map((i) => i.getAttribute('alt')?.replace('Objeto ', '')))).toEqual(
        ['1052', '1052', '3145', '3802', '1052', '3191', '1052', '3802', '6655'],
      )
      await expect(caminos.first()).toContainText(es ? '388 de 1012 partidas' : '388 of 1,012 games')
      await expect(caminos.last()).toContainText(es ? 'Se compra de una vez12 de 38 partidasMuestra chica' : 'Bought all at once12 of 38 gamesSmall sample')
      // Todo dentro de la caja de su core, sin pisarse.
      const afuera = await page.locator('.ficha-caminos').evaluateAll((listas) =>
        listas.flatMap((lista) => {
          const caja = lista.getBoundingClientRect()
          return [...lista.querySelectorAll('*')].filter((e) => {
            const { left, right } = e.getBoundingClientRect()
            return left < caja.left || right > caja.right
          })
        }).length,
      )
      expect(afuera).toBe(0)
      const partes = await cajas(page, '.ficha-caminos .icono, .ficha-caminos .ficha-objetos__flecha, .ficha-caminos__cifras')
      for (const [i, a] of partes.entries()) {
        for (const b of partes.slice(i + 1)) {
          const pisa = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom
          expect(pisa, JSON.stringify([a, b])).toBe(false)
        }
      }
      expect(await desborde(page)).toBeLessThanOrEqual(0)
    })

    test(`campeón en ${idioma} a ${ancho}px con filtros: sin violaciones de axe`, async ({ page }) => {
      await page.addInitScript((i) => localStorage.setItem('genlol.idioma', i), idioma)
      await page.setViewportSize({ width: ancho, height: 900 })
      await simularCampeon(page)
      await page.goto('/campeones/103?rol=MIDDLE&tier=GOLD&region=la2')
      await expect(panel(page, idioma === 'es' ? 'Objetos' : 'Items')).toBeVisible()
      await expect(panel(page, idioma === 'es' ? 'Habilidades' : 'Abilities').locator('img').first()).toBeVisible()
      expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([])
    })
  }
}
