# Estadísticas de campeón calculadas al leer desde las Partidas guardadas

La sección de campeones muestra, por campeón, cuánto se jugó cada Rol y su winrate, con filtros de Rol, tier y región. Riot no publica estadísticas por campeón, así que salen de lo que GenLoL ya tiene. Este ADR fija el origen, la forma de calcularlas y sus límites (KAN-106). El endpoint es `GET /campeones/{id}/estadisticas`; KAN-107 y KAN-108 le suman runas, hechizos, habilidades e ítems con las mismas reglas.

Enmendado en parte por el [ADR 0008](0008-muestra-apex.md) (KAN-111): las estadísticas suman además la Muestra Apex y un pedido puede disparar en segundo plano el ciclo que la alimenta.

## Origen: solo Partidas guardadas

Se usan las Partidas importadas por las búsquedas y Actualizaciones de los usuarios. No se llama a Riot para esto.

- **Solo Ranked Solo/Duo (420), sin Remakes.** Es la cola donde el Rol y el campeón se eligen en serio; mezclar Flex, Normal o ARAM compararía partidas distintas. Los Abandonos sí cuentan: la Partida se jugó y tiene resultado. Un Participante sin Rol queda fuera.
- **Todos los parches.** Con la base actual, cortar por parche dejaría la mayoría de los campeones sin muestra.
- **Tier exacto**, con la regla de KAN-81 (`TierDelParticipante`): el último `rango_registro` del Perfil en la cola de la Partida hasta su inicio; si no hay uno previo, el último de esa cola; sin ninguno, sin tier, y entonces solo cuenta cuando no se filtra por tier. No se agrupan tiers ("Oro o más").

## Sesgo y tamaño de la muestra

La muestra no representa al juego: son Partidas de quienes usan GenLoL y sus compañeros y rivales, con el peso de las regiones desde donde se busca. Además, solo tienen tier los Participantes con rango registrado (los Perfiles buscados y los consultados en Equipos, KAN-79), así que filtrar por tier achica mucho la muestra.

Las muestras chicas no se ocultan: se muestran con su cantidad de Partidas y un aviso en la interfaz. Sin Partidas, la respuesta es 200 con ceros y `winrate` nulo.

## Cálculo al leer, con caché

Cada pedido agrega sobre `participante` por campeón (índice `participante_campeon_rol_idx`, V24), con un tope de 2 segundos por consulta. El resultado se guarda en memoria 10 minutos (hasta 500 combinaciones de campeón, Rol, tier y región, `genlol.campeones.cache`), con un solo cálculo en vuelo por combinación. Los errores no se guardan, ni los resultados sin ninguna Partida. El endpoint tiene además un tope por IP.

No hay tablas acumuladas: a diferencia de `rasgo_media` o de los benchmarks, el volumen actual se agrega en milisegundos, y un acumulado obligaría a un backfill y a restar al borrar Partidas. **Cuándo revisarlo**: si la consulta se acerca a los 2 segundos, si sus errores aparecen en los logs o si hacen falta cortes (por parche, matchups) que hagan el agregado mucho más caro. Ahí se pasa a tablas acumuladas al guardar cada Partida.

Con varias instancias, cada una tendría su caché: los números podrían diferir hasta 10 minutos entre ellas.

## Alternativas descartadas

- **Muestreo representativo de todos los tiers** (recorrer jugadores de League-v4): no entra en la cuota de la development key. Se revisa con la production key (KAN-15). Mientras tanto, KAN-111 suma aparte una muestra gradual de Partidas de jugadores Apex.
- **Datos de sitios de terceros**: no hay una API autorizada para eso.
- **Tablas acumuladas desde el principio**: ver arriba.
