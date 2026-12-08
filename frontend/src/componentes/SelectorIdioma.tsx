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
          lang={opcion}
          aria-pressed={idioma === opcion}
          // El nombre accesible incluye el texto visible (WCAG 2.5.3) y el nombre del idioma.
          aria-label={`${t(`idioma.${opcion}.corto`)} · ${t(`idioma.${opcion}.nombre`)}`}
          onClick={() => cambiarIdioma(opcion)}
        >
          {t(`idioma.${opcion}.corto`)}
        </button>
      ))}
    </div>
  )
}
