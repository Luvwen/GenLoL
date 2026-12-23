# GenLoL

Herramienta web para que un jugador de League of Legends vea qué tan bien jugó cada partida y si mejora con el tiempo.

## Language

### Jugadores

**Perfil**:
Una cuenta de Riot. Se busca por su Riot ID (Nombre#TAG) y región, pero su identidad es la de la cuenta: si cambia el Riot ID o la región, sigue siendo el mismo Perfil.
_Avoid_: cuenta, usuario, invocador

**Rol**:
La posición que el jugador realmente ocupó en una Partida, aunque difiera de la asignada en la selección.
_Avoid_: línea, posición asignada

**Duo probable**:
Dos jugadores del mismo equipo en una Partida que ya jugaron juntos, en el mismo equipo, 2 o más Partidas guardadas. Es una inferencia: no confirma que hayan entrado juntos a la cola.
_Avoid_: dúo, premade, grupo

### Partidas

**Partida**:
Un juego de League of Legends en el que participó un Perfil.
_Avoid_: game, match

**Partida evaluable**:
Una Partida de Ranked Solo/Duo, Ranked Flex o Normal Draft; son las únicas que llevan Nota.
_Avoid_: partida rankeada

**Remake**:
Una Partida terminada anticipadamente por remake; nunca lleva Nota.

**Abandono**:
Un jugador marcado por Riot como AFK o leaver, o desconectado más del 25% de la Partida.
_Avoid_: AFK, leaver, desconexión

**Partida marcada**:
Una Partida evaluable con al menos un Abandono.

**Actualización**:
La importación de las Partidas nuevas de un Perfil, disparada a demanda por quien lo consulta.
_Avoid_: sync, refresh, sincronización

### Campeones

**Estadísticas de campeón**:
Cuántas Partidas y victorias tiene un campeón, por Rol, y sus runas, hechizos, Prioridad de habilidades e ítems más jugados, en las Partidas de Ranked Solo/Duo (sin Remakes) guardadas en GenLoL más las de la Muestra Apex, con filtros de tier y región. Describen nuestra muestra, no todo el juego.
_Avoid_: tier list, meta, winrate global

**Pick rate**:
Qué porcentaje de las Partidas de las Estadísticas de campeón tiene a ese campeón en un Rol. Con filtro de Tier se mide sobre las participaciones de ese Tier, en la misma escala.
_Avoid_: popularidad, tasa de selección

**Ban rate**:
En qué porcentaje de las Partidas con dato de baneos se baneó a un campeón, sin importar el Rol. Las Partidas anteriores a la captura no tienen ese dato, que no es lo mismo que no tener baneos.
_Avoid_: tasa de bloqueo

**Categoría**:
La letra (S, A, B, C o D) que dice cómo queda un campeón frente a los demás de su Rol, según su winrate, su Pick rate y su Ban rate en nuestra muestra (ADR 0009). No es el Tier, que es de los jugadores.
_Avoid_: tier, tier list, puntuación

**Prioridad de habilidades**:
El orden en que un campeón lleva Q, W y E al máximo (5 puntos) en una Partida. Se conoce si al menos dos llegaron; la tercera se deduce.
_Avoid_: orden de habilidades (es la subida nivel por nivel), skill order, maxeo

**Ítem completo**:
Un ítem terminado de la Grieta del Invocador: se arma con componentes y ya no se mejora comprando otro, o es una bota mejorada. No lo son los consumibles, las baratijas, los ítems de apoyo, ni las botas de nivel 3, que mejoran una ya contada.
_Avoid_: ítem legendario, ítem final

**Core**:
Los 3 primeros Ítems completos que compra un campeón en una Partida, en ese orden.
_Avoid_: build (es todo lo que se elige y compra), rush

**Camino de compra**:
El orden en que un campeón compra los componentes de un Ítem completo antes de tenerlo. Se infiere de las compras y la receta: Riot no informa qué componente se usó en cada ítem.
_Avoid_: build path, receta (es la lista de componentes, sin orden)

**Muestra Apex**:
Las Partidas de Ranked Solo/Duo que el ciclo del Resumen Apex ya descarga, guardadas con sus 10 participantes (campeón, Rol, resultado, tier, runas, hechizos, habilidades y compras), sin PUUID ni Riot ID, para las estadísticas de campeón. Es seudónima: el id de la Partida permite saber en Riot quién la jugó. No son Partidas de GenLoL: no aparecen en ningún historial ni llevan Nota (ADR 0008).
_Avoid_: muestra anónima, partidas Apex

### Ranked

**Temporada**:
El período de ranked de Riot con fecha de inicio y de fin. El Rango de un Perfil vuelve a empezar en cada una.
_Avoid_: season, split, act

**Tier**:
El escalón de Riot en ranked, de Hierro a Retador. De Hierro a Diamante se divide en divisiones (IV a I); de Maestro para arriba no.
_Avoid_: liga, elo

**Rango**:
El Tier, la división y los LP de un Perfil en una cola de ranked en un momento dado. Se registra para el Perfil buscado y, desde KAN-79, también bajo demanda para los demás Participantes de una Partida (pestaña Equipos). El rango final de una Temporada es el último que se registró antes de que termine.
_Avoid_: elo, rank, MMR

**Snapshot Apex**:
La foto de Retador, Gran Maestro y Maestro de Solo/Duo y Flex de una región (LAS, LAN, NA o BR), con cada jugador cruzado entre las dos colas por PUUID. Se actualiza a demanda cuando alguien la lee y tiene más de 1 hora; solo se conserva la última publicada. A diferencia de la Actualización de un Perfil, es de una región entera y no de una persona; para este caso el código habla de "refresco del snapshot". Como League-v4 solo trae PUUID, el Riot ID y el ícono de cada jugador se completan de a poco al leer el snapshot, a baja prioridad y con backoff por jugador; el código habla de "enriquecimiento".
_Avoid_: ladder, leaderboard, sync

**Leaderboard**:
La vista de la web que muestra el Snapshot Apex de una región, a la que se llega desde el menú lateral. Es el nombre de la pantalla, no del dato: para la foto de los jugadores se dice Snapshot Apex.
_Avoid_: ranking, tabla

**Resumen Apex**:
Los roles (hasta 2) y los 3 campeones más jugados de un jugador del Snapshot Apex, calculados de sus últimas 10 partidas ranked de Solo/Duo y Flex (mínimo 5). El Resumen solo guarda el agregado; las partidas de Solo/Duo alimentan aparte la Muestra Apex. Se completa de a poco, a baja prioridad y por turnos entre regiones, y se recalcula a los 3 días (ADR 0006).
_Avoid_: stats del jugador, mains

### Evaluación

**Nota**:
El valor de 0 a 10 que mide qué tan bien jugó un Perfil en una Partida evaluable. Un Abandono no lleva Nota.
_Avoid_: score, rating, MVP

**Puesto**:
La posición del 1° al 10° de un jugador dentro de su Partida según su Nota. Los Abandonos quedan últimos y, entre ellos, el que se fue antes queda más abajo.
_Avoid_: ranking, MVP, ACE

**Desglose**:
La explicación de una Nota, métrica por métrica, frente a los otros jugadores de la Partida.

**Versión de lectura**:
La versión de la Fórmula con la que se muestran las Notas: la última que ya recalculó todas las Partidas. Mientras se recalcula una Fórmula nueva, se sigue mostrando la anterior.

**Rasgo de estilo**:
Una forma de jugar medible en una Partida (farmear, colocar o negar visión, participar en kills, divear, morir poco...), comparada con la media de ese personaje y Rol en nuestra base. Describe cómo juega el invocador, no cuánto rinde.

**Fortaleza**:
Un rasgo de estilo de juego en el que el jugador queda claramente por encima de la media de ese personaje y Rol. Describe cómo juega, no cuánto rinde: no forma parte del Desglose ni de la Nota.

**Punto débil**:
Un rasgo de estilo de juego en el que el jugador queda claramente por debajo de la media de ese personaje y Rol.
_Avoid_: error, falla

**Fórmula**:
La regla versionada que convierte las métricas de una Partida en una Nota, con pesos por Rol.

**Etapa de evaluación**:
Contra qué se compara una Nota: contra la Partida (v1), contra pares de mismo Rol, campeón y rango (v2), o contra el propio promedio del Perfil (v3).
