import { useDeferredValue, useEffect, useId, useState, type KeyboardEvent } from 'react'
import { LARGO_BUSQUEDA, ordenarOpciones, type OpcionCampeon } from '../busquedaCampeon'
import { useIdioma } from '../i18n/idioma'

type Props = {
  /** Campeón elegido; undefined = todos. */
  valor: number | undefined
  opciones: readonly OpcionCampeon[]
  /** Más jugados de la cola activa, de más a menos (de /resumen). */
  masJugados: readonly number[]
  onCambio: (campeon: number | undefined) => void
}

function textoResultados(cantidad: number, t: ReturnType<typeof useIdioma>['t']) {
  if (cantidad === 0) return t('filtros.sinCoincidencias')
  return cantidad === 1 ? t('filtros.resultadoUno') : t('filtros.resultados').replace('{n}', String(cantidad))
}

/**
 * Filtro de campeón buscable (KAN-58), con el patrón combobox + listbox de ARIA 1.2: el foco queda
 * en el campo y la opción activa se indica con aria-activedescendant. Flechas, Enter y Escape.
 * Arriba "Todos", después los 5 más jugados de la cola y el resto en orden alfabético.
 */
export function ComboCampeon({ valor, opciones, masJugados, onCambio }: Props) {
  const { t, idioma } = useIdioma()
  const id = useId()
  const idLista = `${id}-lista`
  const [abierto, setAbierto] = useState(false)
  const [texto, setTexto] = useState('')
  const [activa, setActiva] = useState(0)

  // El campo muestra cada tecla al instante; filtrar ~170 campeones puede ir un render detrás (KAN-65).
  // Lista, teclado y anuncio usan el mismo texto diferido, así nunca se desfasan entre sí.
  const busqueda = useDeferredValue(texto)
  const { masJugados: arriba, resto } = ordenarOpciones(opciones, masJugados, busqueda, idioma)
  // Lista plana para el teclado: "Todos" (solo sin búsqueda), más jugados y resto.
  const planas: (OpcionCampeon | null)[] = [...(busqueda === '' ? [null] : []), ...arriba, ...resto]
  const idOpcion = (o: OpcionCampeon | null) => `${id}-${o === null ? 'todos' : o.id}`
  const seleccionado = opciones.find((o) => o.id === valor)
  const activaVisible = abierto && planas.length > 0 ? planas[Math.min(activa, planas.length - 1)] : undefined

  const idActiva = activaVisible !== undefined ? idOpcion(activaVisible) : undefined
  useEffect(() => {
    if (idActiva === undefined) return
    // jsdom no implementa scrollIntoView.
    document.getElementById(idActiva)?.scrollIntoView?.({ block: 'nearest' })
  }, [idActiva])

  const abrir = () => {
    if (abierto) return
    setAbierto(true)
    // Abre con el elegido activo, para seguir desde ahí con las flechas.
    const indice = planas.findIndex((o) => (o?.id ?? undefined) === valor)
    setActiva(Math.max(indice, 0))
  }
  const cerrar = () => {
    setAbierto(false)
    setTexto('')
  }
  const elegir = (o: OpcionCampeon | null) => {
    onCambio(o?.id)
    cerrar()
  }

  const alTeclado = (e: KeyboardEvent<HTMLInputElement>) => {
    switch (e.key) {
      case 'ArrowDown':
      case 'ArrowUp': {
        e.preventDefault()
        if (!abierto) return abrir()
        if (planas.length === 0) return
        const paso = e.key === 'ArrowDown' ? 1 : -1
        setActiva((i) => (Math.min(i, planas.length - 1) + paso + planas.length) % planas.length)
        return
      }
      case 'Enter':
        if (abierto && activaVisible !== undefined) {
          e.preventDefault()
          elegir(activaVisible)
        }
        return
      case 'Escape':
        if (abierto) {
          e.preventDefault()
          cerrar()
        }
        return
    }
  }

  const opcion = (o: OpcionCampeon | null) => {
    const indice = planas.indexOf(o)
    return (
      <li
        key={idOpcion(o)}
        id={idOpcion(o)}
        role="option"
        aria-selected={(o?.id ?? undefined) === valor}
        className={`combo__opcion${o === activaVisible ? ' combo__opcion--activa' : ''}`}
        // mousedown: elige antes de que el campo pierda el foco y se cierre la lista.
        onMouseDown={() => elegir(o)}
        onMouseMove={() => setActiva(indice)}
      >
        {o === null ? t('filtros.todos') : o.nombre}
      </li>
    )
  }

  const cantidad = arriba.length + resto.length
  return (
    <div className="combo">
      <label className="selector__etiqueta" htmlFor={`${id}-campo`}>
        {t('filtros.campeon')}
      </label>
      <input
        id={`${id}-campo`}
        className="selector__control combo__campo"
        type="text"
        role="combobox"
        aria-expanded={abierto}
        aria-controls={idLista}
        aria-autocomplete="list"
        aria-activedescendant={idActiva}
        autoComplete="off"
        spellCheck={false}
        maxLength={LARGO_BUSQUEDA}
        placeholder={abierto ? t('filtros.buscarCampeon') : t('filtros.todos')}
        value={abierto ? texto : (seleccionado?.nombre ?? '')}
        onChange={(e) => {
          setTexto(e.target.value.slice(0, LARGO_BUSQUEDA))
          setActiva(0)
          setAbierto(true)
        }}
        onClick={abrir}
        onKeyDown={alTeclado}
        onBlur={cerrar}
      />
      {abierto && (
        <ul
          id={idLista}
          role="listbox"
          aria-label={t('filtros.campeon')}
          className="combo__lista"
          // Un clic en la lista (barra de scroll, títulos) no le quita el foco al campo ni la cierra.
          onMouseDown={(e) => e.preventDefault()}
        >
          {busqueda === '' && opcion(null)}
          {arriba.length > 0 && (
            <li role="presentation">
              <ul role="group" aria-labelledby={`${id}-g1`} className="combo__grupo">
                <li role="presentation" id={`${id}-g1`} className="combo__titulo">
                  {t('filtros.masJugados')}
                </li>
                {arriba.map(opcion)}
              </ul>
            </li>
          )}
          {/* Sin más jugados no hay grupos: las opciones van directo en la lista. */}
          {resto.length > 0 && arriba.length === 0 && resto.map(opcion)}
          {resto.length > 0 && arriba.length > 0 && (
            <li role="presentation">
              <ul role="group" aria-labelledby={`${id}-g2`} className="combo__grupo">
                <li role="presentation" id={`${id}-g2`} className="combo__titulo">
                  {t('filtros.restoCampeones')}
                </li>
                {resto.map(opcion)}
              </ul>
            </li>
          )}
          {cantidad === 0 && (
            <li role="presentation" className="combo__vacio">
              {t('filtros.sinCoincidencias')}
            </li>
          )}
        </ul>
      )}
      {/* Siempre montado: anuncia cuántos resultados hay mientras se escribe. */}
      <p className="solo-lector" role="status">
        {abierto && busqueda !== '' ? textoResultados(cantidad, t) : ''}
      </p>
    </div>
  )
}
