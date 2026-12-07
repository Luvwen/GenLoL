import { useEffect } from 'react'
import { useIdioma } from '../i18n/idioma'
import { DOCUMENTOS, EMAIL_CONTACTO, type Documentos } from './textos'

/** Texto con {email} → texto con un enlace al correo de contacto. Todo lo demás es texto plano. */
function ConEmail({ texto }: { texto: string }) {
  const partes = texto.split('{email}')
  return (
    <>
      {partes.map((parte, i) => (
        <span key={i}>
          {parte}
          {i < partes.length - 1 && (
            <a className="enlace" href={`mailto:${EMAIL_CONTACTO}`}>
              {EMAIL_CONTACTO}
            </a>
          )}
        </span>
      ))}
    </>
  )
}

/** Página de un documento legal en el idioma activo (KAN-26). */
export function DocumentoLegal({ documento }: { documento: keyof Documentos }) {
  const { idioma } = useIdioma()
  const doc = DOCUMENTOS[idioma][documento]

  useEffect(() => {
    window.scrollTo({ top: 0 })
  }, [documento])

  return (
    <article className="legal">
      <header className="legal__cabecera">
        <h1 className="legal__titulo">{doc.titulo}</h1>
        <p className="legal__fecha">{doc.actualizado}</p>
      </header>
      {doc.secciones.map((seccion) => (
        <section key={seccion.titulo} className="legal__seccion">
          <h2 className="legal__subtitulo">{seccion.titulo}</h2>
          {seccion.parrafos.map((parrafo, i) => (
            <p key={i}>
              <ConEmail texto={parrafo} />
            </p>
          ))}
          {seccion.lista && (
            <ul className="legal__lista">
              {seccion.lista.map((item, i) => (
                <li key={i}>{item}</li>
              ))}
            </ul>
          )}
        </section>
      ))}
    </article>
  )
}
