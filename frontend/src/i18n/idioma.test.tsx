import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { SelectorIdioma } from '../componentes/SelectorIdioma'
import { en } from './en'
import { es } from './es'
import { idiomaInicial, ProveedorIdioma, useIdioma } from './idioma'

function Lema() {
  const { t } = useIdioma()
  return <p>{t('app.lema')}</p>
}

describe('idioma', () => {
  it('cambia todos los textos sin recargar y recuerda la elección', async () => {
    render(
      <ProveedorIdioma>
        <SelectorIdioma />
        <Lema />
      </ProveedorIdioma>,
    )
    expect(screen.getByText(es['app.lema'])).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'EN' }))

    expect(screen.getByText(en['app.lema'])).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'EN' })).toHaveAttribute('aria-pressed', 'true')
    expect(localStorage.getItem('genlol.idioma')).toBe('en')
    expect(document.documentElement.lang).toBe('en')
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
