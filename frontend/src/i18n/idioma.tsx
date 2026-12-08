import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { en } from './en'
import { es, type Clave, type Diccionario } from './es'

export type Idioma = 'es' | 'en'
export const IDIOMAS: readonly Idioma[] = ['es', 'en']
const CLAVE_GUARDADA = 'genlol.idioma'

const DICCIONARIOS: Record<Idioma, Partial<Diccionario>> = { es, en }

/** Idioma guardado; si no, el del navegador si es ES o EN; si no, EN (decidido 2026-12-05). */
export function idiomaInicial(guardado: string | null, delNavegador: readonly string[]): Idioma {
  if (guardado === 'es' || guardado === 'en') return guardado
  for (const etiqueta of delNavegador) {
    const base = etiqueta.toLowerCase().split('-')[0]
    if (base === 'es' || base === 'en') return base
  }
  return 'en'
}

type Contexto = {
  idioma: Idioma
  cambiarIdioma: (idioma: Idioma) => void
  t: (clave: Clave) => string
}

const ContextoIdioma = createContext<Contexto | null>(null)

function leerGuardado(): string | null {
  try {
    return localStorage.getItem(CLAVE_GUARDADA)
  } catch {
    return null
  }
}

type Props = {
  children: ReactNode
  /** Para tests: reemplaza los textos de un idioma. */
  diccionarios?: Partial<Record<Idioma, Partial<Diccionario>>>
}

export function ProveedorIdioma({ children, diccionarios }: Props) {
  const [idioma, setIdioma] = useState<Idioma>(() => idiomaInicial(leerGuardado(), navigator.languages ?? []))

  useEffect(() => {
    document.documentElement.lang = idioma
  }, [idioma])

  const cambiarIdioma = useCallback((nuevo: Idioma) => {
    setIdioma(nuevo)
    try {
      localStorage.setItem(CLAVE_GUARDADA, nuevo)
    } catch {
      // Sin almacenamiento (modo privado estricto): el idioma vale solo para esta visita.
    }
  }, [])

  const valor = useMemo<Contexto>(() => {
    const actual = { ...DICCIONARIOS[idioma], ...diccionarios?.[idioma] }
    const respaldo = { ...DICCIONARIOS.en, ...diccionarios?.en }
    // Clave faltante: inglés y, si tampoco está, la clave misma (se nota en pantalla y en los tests).
    const t = (clave: Clave) => actual[clave] ?? respaldo[clave] ?? clave
    return { idioma, cambiarIdioma, t }
  }, [idioma, cambiarIdioma, diccionarios])

  return <ContextoIdioma.Provider value={valor}>{children}</ContextoIdioma.Provider>
}

export function useIdioma(): Contexto {
  const contexto = useContext(ContextoIdioma)
  if (!contexto) throw new Error('useIdioma fuera de ProveedorIdioma')
  return contexto
}
