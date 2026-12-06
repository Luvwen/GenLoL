import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { SelectorIdioma } from '../componentes/SelectorIdioma'
import { en } from './en'
import { es } from './es'
import { idiomaInicial, ProveedorIdioma, useIdioma } from './idioma'

function Lema() {
  const { t } = useIdioma()
  return <p>{t('app.lema')}</p>
}

describe('idioma', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('cambia todos los textos sin recargar y recuerda la elección', async () => {
    render(
      <ProveedorIdioma>
        <SelectorIdioma />
        <Lema />
      </ProveedorIdioma>,
    )
    expect(screen.getByText(es['app.lema'])).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))

    expect(screen.getByText(en['app.lema'])).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'EN · English' })).toHaveAttribute('aria-pressed', 'true')
    expect(localStorage.getItem('genlol.idioma')).toBe('en')
    expect(document.documentElement.lang).toBe('en')
  })

  it('al volver a montar (recargar) arranca en el idioma elegido', async () => {
    const { unmount } = render(
      <ProveedorIdioma>
        <SelectorIdioma />
      </ProveedorIdioma>,
    )
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))
    unmount()

    render(
      <ProveedorIdioma>
        <Lema />
      </ProveedorIdioma>,
    )

    expect(screen.getByText(en['app.lema'])).toBeInTheDocument()
  })

  it('con el navegador en francés y nada guardado arranca en inglés', () => {
    localStorage.clear()
    vi.spyOn(navigator, 'languages', 'get').mockReturnValue(['fr-FR', 'fr'])

    render(
      <ProveedorIdioma>
        <Lema />
      </ProveedorIdioma>,
    )

    expect(screen.getByText(en['app.lema'])).toBeInTheDocument()
  })

  it('sin localStorage disponible funciona igual, solo sin recordar', async () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('bloqueado')
    })
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('bloqueado')
    })
    vi.spyOn(navigator, 'languages', 'get').mockReturnValue(['es-AR'])

    render(
      <ProveedorIdioma>
        <SelectorIdioma />
        <Lema />
      </ProveedorIdioma>,
    )
    await userEvent.click(screen.getByRole('button', { name: /^EN/ }))

    expect(screen.getByText(en['app.lema'])).toBeInTheDocument()
  })

  it('arranca con lo guardado, si no con el navegador en ES o EN, y si no en inglés', () => {
    expect(idiomaInicial('es', ['en-US'])).toBe('es')
    expect(idiomaInicial(null, ['es-AR', 'en'])).toBe('es')
    expect(idiomaInicial(null, ['fr-FR', 'en-GB'])).toBe('en')
    expect(idiomaInicial(null, ['pt-BR', 'fr'])).toBe('en')
    expect(idiomaInicial('xx', [])).toBe('en')
  })

  it('una clave que falta en el idioma actual cae al inglés', () => {
    render(
      <ProveedorIdioma diccionarios={{ es: { 'app.lema': undefined } as never }}>
        <Lema />
      </ProveedorIdioma>,
    )

    expect(screen.getByText(en['app.lema'])).toBeInTheDocument()
  })

  it('el inglés traduce todas las claves del español', () => {
    expect(Object.keys(en).sort()).toEqual(Object.keys(es).sort())
    expect(Object.values(en).every((texto) => texto.trim().length > 0)).toBe(true)
  })
})
