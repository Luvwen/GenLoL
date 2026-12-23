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

Cada pedido que no está en la caché hace hasta dos lecturas sobre las Partidas del campeón (índice `participante_campeon_rol_idx`, V24, y el de la muestra): un conteo agrupado por Rol y, si el Rol aplicado tiene Partidas, sus filas para los bloques (ver abajo). Cada una tiene un tope de 2 segundos. El resultado se guarda en memoria 10 minutos (hasta 500 combinaciones de campeón, Rol, tier y región, `genlol.campeones.cache`), con un solo cálculo en vuelo por combinación. Los errores no se guardan, ni los resultados sin ninguna Partida. El endpoint tiene además un tope por IP.

No hay tablas acumuladas: a diferencia de `rasgo_media` o de los benchmarks, el volumen actual se calcula en menos de un segundo, y un acumulado obligaría a un backfill y a restar al borrar Partidas. **Cuándo revisarlo**: si la consulta se acerca a los 2 segundos, si sus errores aparecen en los logs o si hacen falta cortes (por parche, matchups) que hagan el agregado mucho más caro. Ahí se pasa a tablas acumuladas al guardar cada Partida.

Con varias instancias, cada una tendría su caché: los números podrían diferir hasta 10 minutos entre ellas.

## Runas, hechizos y habilidades (KAN-107)

Los tres bloques salen de una sola segunda consulta, con las filas del campeón en el Rol aplicado y los mismos filtros, exclusiones y deduplicación que el conteo. Se recorren en tandas de 500 (cursor) y se acumulan una a una, sin guardarlas: la memoria depende de cuántas opciones distintas hay, no de cuántas Partidas. Las dos consultas van en una misma transacción de solo lectura `REPEATABLE READ`, así ven las mismas Partidas. El timeout de la consulta no cubre los viajes siguientes del cursor, por eso la transacción fija además un `statement_timeout` de 2 segundos, que la base aplica a cada viaje, y la lectura de filas se corta al pasar los 2 segundos en total. Ese total se mira al llegar cada fila: si el último viaje se traba, la lectura puede tardar hasta unos 4 segundos.

Agregar en la base se descartó: la prioridad de habilidades exige recorrer cada lista en orden y los empates, comparar listas; en SQL serían tres agregaciones más, difíciles de leer y de probar sin base.

**Prioridad de habilidades**: es el orden en que Q, W y E llegan a 5 puntos (contando el momento del quinto). Con dos al máximo la tercera se deduce; con menos, la Partida no cuenta en el bloque, porque no se puede saber qué se iba a priorizar. Las Partidas cortas quedan fuera. La regla supone tres habilidades básicas de 5 puntos: en campeones con otra progresión puede excluir Partidas o no describirlos bien.

Las reglas de cada bloque, los nulos y los desempates están en `docs/api-lectura.md`.

## Alternativas descartadas

- **Muestreo representativo de todos los tiers** (recorrer jugadores de League-v4): no entra en la cuota de la development key. Se revisa con la production key (KAN-15). Mientras tanto, KAN-111 suma aparte una muestra gradual de Partidas de jugadores Apex.
- **Datos de sitios de terceros**: no hay una API autorizada para eso.
- **Tablas acumuladas desde el principio**: ver arriba.
