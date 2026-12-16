# Snapshot Apex a demanda, sin worker

El Snapshot Apex (Challenger, Grandmaster y Master de Solo/Duo y Flex en LAS, LAN, NA y BR) se refresca a demanda: una lectura con el snapshot vencido (TTL de 1 hora) dispara el refresco y responde enseguida con lo ya publicado. No hay worker, cron ni `@Scheduled`: Render Free no tiene workers y la API se duerme sin tráfico, así que un proceso periódico no corre cuando no hay quien lea. Esto reemplaza, solo para este caso, la renuncia a la sincronización en segundo plano del ADR 0004.

Para que el refresco a demanda no se convierta en una avalancha, hay un único refresco por región y cola: single-flight en memoria dentro de la instancia y una toma atómica en la base (`UPDATE` condicionado al TTL, a un lease de 5 minutos y al backoff por fallas), que también cubre varias instancias. Las tres llamadas de League-v4 de cada refresco van por el cupo de baja prioridad del cliente de Riot (el 30% de cada ventana queda para las búsquedas): sin cupo no esperan, la falla se registra con backoff exponencial (de 1 a 30 minutos) y se sigue sirviendo el snapshot anterior.

Cada refresco guarda unas 10.000 filas de Master solo en NA, y unas 40.000 entre las cuatro regiones y las dos colas. Con una copia por hora, Neon Free se llenaría en pocos días, así que al publicar un snapshot nuevo se borran los anteriores de esa región y cola (el usuario lo autorizó en KAN-89). Solo se conserva el snapshot publicado, y la publicación es una transacción: si falla, queda el anterior.

## Enriquecimiento de jugadores (KAN-90)

Las listas Apex traen PUUID sin Riot ID ni ícono. Se completan con la misma lógica a demanda: la lectura del snapshot dispara un ciclo por región y cola, sin worker ni cron. Cada ciclo toma un lease en la base (que a la vez fija el intervalo mínimo de 2 minutos entre ciclos), procesa como máximo 10 jugadores del mejor al peor posicionado (account-v1 por PUUID y summoner-v4, hasta 20 llamadas) y usa solo el cupo de baja prioridad: sin cupo o ante un 429 corta y retoma en el próximo ciclo, así las búsquedas conservan su 30%. Lo obtenido se guarda en `apex_jugador` y se reutiliza entre snapshots; el Riot ID se refresca cada 7 días. Los fallos de un jugador (404) se registran con backoff y no frenan al resto.

