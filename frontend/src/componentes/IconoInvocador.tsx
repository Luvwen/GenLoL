import { useEffect, useState } from 'react'
import { cargarVersion, esIconoId, urlIcono } from '../api/dataDragon'
import { useIdioma, type Idioma } from '../i18n/idioma'

type Props = {
  iconoId: number | null | undefined
  nombre: string
  cargar?: (idioma: Idioma) => Promise<string>
}

/** Ícono chico de invocador. Sin ícono válido, o si la imagen falla, queda la inicial. */
export function IconoInvocador({ iconoId, nombre, cargar = cargarVersion }: Props) {
  const { idioma } = useIdioma()
  const [version, setVersion] = useState<string | null>(null)
  const [rota, setRota] = useState<string | null>(null)
  const idValido = esIconoId(iconoId)

  useEffect(() => {
    if (!idValido) return
    let vigente = true
    cargar(idioma).then(
      (v) => {
        if (vigente) setVersion(v)
      },
      () => {
        // Data Dragon caído: queda la inicial.
      },
    )
    return () => {
      vigente = false
    }
  }, [idValido, idioma, cargar])

  const url = idValido ? urlIcono(version, iconoId) : null
  return url && rota !== url ? (
    <img
      className="icono-invocador"
      src={url}
      alt=""
      width={32}
      height={32}
      loading="lazy"
      referrerPolicy="no-referrer"
      onError={() => setRota(url)}
    />
  ) : (
    <span className="icono-invocador icono-invocador--reemplazo" aria-hidden="true">
      {Array.from(nombre.trim())[0]?.toUpperCase() ?? ''}
    </span>
  )
}
