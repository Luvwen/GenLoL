import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import axe from 'axe-core'
import { useState } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { regionGuardada, type CodigoRegion } from '../regiones'
import { renderizar } from '../test-utils'
import { Boton } from './Boton'
import { CampoTexto } from './CampoTexto'
import { Cargando, ErrorEstado, Vacio } from './Estados'
import { SelectorIdioma } from './SelectorIdioma'
import { SelectorRegion } from './SelectorRegion'
import { Tarjeta } from './Tarjeta'

function RegionControlada() {
  const [region, setRegion] = useState<CodigoRegion>(regionGuardada())
  return <SelectorRegion valor={region} onCambio={setRegion} />
}

describe('componentes base', () => {
  it('el botón en carga queda deshabilitado y avisa que está ocupado', async () => {
    const alHacerClic = vi.fn()
    renderizar(
      <Boton cargando onClick={alHacerClic}>
        Buscar
      </Boton>,
    )
    const boton = screen.getByRole('button', { name: 'Buscar' })

    await userEvent.click(boton)

    expect(boton).toBeDisabled()
    expect(boton).toHaveAttribute('aria-busy', 'true')
    expect(alHacerClic).not.toHaveBeenCalled()
  })

  it('el campo asocia su etiqueta y su error', () => {
    renderizar(<CampoTexto etiqueta="Riot ID" error="Formato inválido" />)

    const campo = screen.getByLabelText('Riot ID')
    expect(campo).toHaveAttribute('aria-invalid', 'true')
    expect(campo).toHaveAccessibleDescription('Formato inválido')
  })

  it('los estados de carga, error y vacío tienen sus textos y el error permite reintentar', async () => {
    const reintentar = vi.fn()
    renderizar(
      <>
        <Cargando />
        <ErrorEstado onReintentar={reintentar} />
        <Vacio />
      </>,
    )

    expect(screen.getByRole('status')).toHaveTextContent('Cargando…')
    expect(screen.getByRole('alert')).toHaveTextContent('Algo salió mal')
    expect(screen.getByText('No hay nada para mostrar.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(reintentar).toHaveBeenCalledOnce()
  })

  it('el selector lista todas las regiones y guarda la elegida', async () => {
    const { unmount } = renderizar(<RegionControlada />)
    const selector = screen.getByLabelText('Región')
    // Las 15 plataformas de Plataforma.java, ni una más ni una menos.
    expect(screen.getAllByRole('option').map((o) => (o as HTMLOptionElement).value).sort()).toEqual(
      ['br1', 'eun1', 'euw1', 'jp1', 'kr', 'la1', 'la2', 'me1', 'na1', 'oc1', 'ru', 'sg2', 'tr1', 'tw2', 'vn2'],
    )
    expect(screen.getByRole('option', { name: 'LAS · Latinoamérica Sur' })).toBeInTheDocument()
    expect(selector).toHaveValue('la2')

    await userEvent.selectOptions(selector, 'euw1')
    unmount()
    renderizar(<RegionControlada />)

    expect(screen.getByLabelText('Región')).toHaveValue('euw1')
  })

  it('los componentes base no tienen fallas de accesibilidad y se usan con teclado', async () => {
    const { container } = renderizar(
      <Tarjeta aria-label="Demo">
        <SelectorIdioma />
        <CampoTexto etiqueta="Riot ID" ayuda="Nombre#TAG" />
        <RegionControlada />
        <Boton>Buscar</Boton>
        <ErrorEstado onReintentar={() => {}} />
      </Tarjeta>,
    )

    // jsdom no calcula colores: el contraste se revisa en el navegador (e2e).
    const resultado = await axe.run(container, { rules: { 'color-contrast': { enabled: false } } })
    expect(resultado.violations).toEqual([])

    await userEvent.tab()
    expect(screen.getByRole('button', { name: /^ES/ })).toHaveFocus()
    await userEvent.tab()
    expect(screen.getByRole('button', { name: /^EN/ })).toHaveFocus()
    await userEvent.tab()
    expect(screen.getByLabelText('Riot ID')).toHaveFocus()
  })
})
