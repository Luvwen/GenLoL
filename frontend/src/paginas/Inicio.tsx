import { useState } from 'react'
import { BusquedasRecientes } from '../componentes/BusquedasRecientes'
import { QueEsLaNota } from '../componentes/QueEsLaNota'
import { useIdioma } from '../i18n/idioma'
import { borrarRecientes, leerRecientes } from '../recientes'
import { Busqueda } from './Busqueda'

export function Inicio() {
  const { t } = useIdioma()
  const [recientes, setRecientes] = useState(leerRecientes)
  return (
    <div className="inicio">
      <h1 className="inicio__marca">{t('app.nombre')}</h1>
      <p className="inicio__lema">{t('app.lema')}</p>
      <Busqueda />
      <BusquedasRecientes
        recientes={recientes}
        onBorrar={() => {
          borrarRecientes()
          setRecientes([])
        }}
      />
      <QueEsLaNota />
    </div>
  )
}
