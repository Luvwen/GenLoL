import { IDIOMAS, useIdioma } from '../i18n/idioma'

export function SelectorIdioma() {
  const { idioma, cambiarIdioma, t } = useIdioma()
  return (
    <div className="selector-idioma" role="group" aria-label={t('idioma.etiqueta')}>
      {IDIOMAS.map((opcion) => (
        <button
          key={opcion}
          type="button"
          className="selector-idioma__opcion"
          aria-pressed={idioma === opcion}
          onClick={() => cambiarIdioma(opcion)}
        >
          {opcion.toUpperCase()}
        </button>
      ))}
    </div>
  )
}
