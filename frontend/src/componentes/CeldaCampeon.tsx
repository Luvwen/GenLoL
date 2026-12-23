import { useState } from 'react'
import { useCatalogoCampeones } from './Campeon'

/**
 * Celda de la grilla de campeones (KAN-109): ícono cuadrado y nombre debajo. Recibe solo el id
 * numérico para poder envolverla en un enlace (KAN-110); hoy no es interactiva.
 */
export function CeldaCampeon({ id }: { id: number }) {
  const campeon = useCatalogoCampeones()?.get(id)
  const [imagenRota, setImagenRota] = useState<string | null>(null)
  if (!campeon) return null

  return (
    <div className="celda-campeon">
      {imagenRota === campeon.imagen ? (
        // Imagen rota: un marcador del mismo tamaño mantiene la alineación.
        <span className="celda-campeon__imagen" aria-hidden="true" data-testid="campeon-marcador" />
      ) : (
        // Decorativa: el nombre va debajo como texto.
        <img
          className="celda-campeon__imagen"
          src={campeon.imagen}
          alt=""
          width={96}
          height={96}
          loading="lazy"
          referrerPolicy="no-referrer"
          onError={() => setImagenRota(campeon.imagen)}
        />
      )}
      <span className="celda-campeon__nombre">{campeon.nombre}</span>
    </div>
  )
}
