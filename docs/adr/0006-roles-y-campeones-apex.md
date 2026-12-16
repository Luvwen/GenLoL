# Roles y campeones de los jugadores Apex desde sus últimas partidas ranked

El Leaderboard tiene las columnas Roles y Campeones, pero vacías: el Snapshot Apex (League-v4) y el enriquecimiento (account-v1 y summoner-v4, KAN-90) no traen con qué jugó cada uno. Para eso hay que mirar sus partidas en Match-V5. Este ADR fija la fuente, el costo y los límites (KAN-100). La implementación está en KAN-101, los filtros del endpoint en KAN-102 y la interfaz en KAN-103.

## Fuente: Match-V5 por PUUID, solo ranked

Por jugador se piden los ids de sus últimas partidas ranked (`/lol/match/v5/matches/by-puuid/{puuid}/ids?type=ranked&count=10`) y el detalle de cada una (`/lol/match/v5/matches/{id}`). Del detalle se lee solo su fila de `participants`: `teamPosition` y `championId`. Igual se descarta toda partida cuyo `queueId` no sea 420 (Solo/Duo) o 440 (Flex). Solo/Duo y Flex se cuentan juntas: el rol y los campeones son del jugador, no de la cola.

No se reutiliza `participante`: exige un Perfil (`perfil_id NOT NULL`) y no tiene PUUID. Crear Perfiles para jugadores que nunca usaron GenLoL ensuciaría el historial, los benchmarks y "Jugaste con". Tampoco se guarda ninguna Partida ni ningún dato de los otros nueve participantes: de cada jugador Apex queda solo el resumen agregado.

## Qué se calcula

- **Ventana**: las últimas 10 partidas ranked (N = 10). Con 20 el costo casi se duplica y el top cambia poco.
- **Mínimo**: con menos de 5 partidas válidas no hay resumen; la interfaz muestra "—" como hoy.
- **Roles**: los `teamPosition` (TOP, JUNGLE, MIDDLE, BOTTOM, UTILITY) con al menos el 30% de las partidas válidas, hasta 2, del más al menos jugado. Un `teamPosition` vacío o desconocido no suma rol, pero la partida sí cuenta para los campeones.
- **Campeones**: los 3 más jugados; a igual cantidad gana el jugado más recientemente, para que el orden sea determinista.

## Presupuesto de llamadas

Las cuatro regiones del Leaderboard (LA1, LA2, NA1 y BR1) usan el mismo cluster de Match-V5, AMERICAS. Es decir, un solo cupo de 100 pedidos cada 120 segundos con la development key, compartido con las búsquedas, la importación de partidas, los rangos del detalle y el enriquecimiento. El limitador ya deja el 30% de cada ventana para las búsquedas.

Cada jugador cuesta 11 pedidos (1 de ids y 10 de detalle). Cubrir los ~20.000 a 40.000 jugadores del snapshot llevaría cientos de miles de pedidos, semanas de cupo con la development key. Por eso la cobertura es parcial y progresiva, y se decide así:

- **Llamadas de baja prioridad**: variantes `SiHayCupo` de `idsDePartidas` y `partida` (como las de rangos y cuentas). Sin cupo no esperan: el ciclo corta y retoma después.
- **Un ciclo por cluster**, no por región y cola: un lease global en la base, de 2 minutos, que a la vez fija el intervalo mínimo entre ciclos.
- **Tope de 2 jugadores por ciclo**: hasta 22 pedidos cada 2 minutos, menos de un cuarto de la ventana. Deja lugar al enriquecimiento y a la reserva de búsquedas.
- **Orden**: del mejor al peor posicionado en Solo/Duo y, con eso, Flex. Las primeras páginas de cada región, que son las que más se miran, se completan primero.
- **Disparo**: como en el ADR 0005, desde la lectura del Leaderboard, sin worker, cron ni `@Scheduled`. Sin tráfico no se gasta nada.
- **Corte ante 429**: el limitador respeta `Retry-After`; el jugador que falla queda con backoff (10 min × 2^fallas, tope 24 h), como en `apex_jugador`.
- **Interruptor**: `genlol.apex.roles-campeones.habilitado`, para apagar la ingesta sin desplegar código si compite con los usuarios.

Con tráfico constante son unos 60 jugadores por hora. Las primeras 100 posiciones de Solo/Duo de las cuatro regiones (≈400 jugadores) se cubren en unas 7 horas de uso. Con la production key (KAN-15) se suben los límites del cliente y el tope por ciclo en la configuración, sin cambiar el diseño. La development key vence cada 24 horas: es para desarrollo, no para abrir esto al público.

## Vigencia y retención

El resumen se recalcula a los 3 días (`ttl`), siguiendo el mismo orden. Mientras tanto se sirve el anterior. Recalcularlo con el TTL de 1 hora del snapshot no entra en el cupo: el snapshot se refresca con 3 pedidos por región y cola, el resumen cuesta 11 por jugador.

Se guarda en una tabla aparte por PUUID, con FK a `apex_jugador` y `ON DELETE CASCADE`. Así sigue la misma regla que el Riot ID y el ícono, que ya declara la política de privacidad: sin plazo fijo, y se borra a pedido del titular o cuando Riot informa una baja. Borrarlo a mano o purgar es una operación de borrado: requiere el OK explícito del usuario y la copia previa.

## Privacidad

Son datos de jugadores que no usaron GenLoL, públicos en la API de Riot. La finalidad es la misma estadística pública del Leaderboard, con la misma base (interés legítimo, datos de fuentes de acceso público) y con minimización: solo roles, campeones y la cantidad de partidas analizadas; ni ids de partida, ni rivales, ni aliados. El PUUID no sale en la API pública ni en los logs, que registran solo contadores.

La política de privacidad sí cambia: la sección del ranking hoy enumera PUUID, Riot ID, ícono y datos de la liga. KAN-101 le agrega, en ES y EN, los roles y campeones más jugados calculados de las últimas partidas ranked.

## Datos parciales

Hasta completar la cobertura, la mayoría de los jugadores no tiene resumen. La API devuelve `roles` y `campeones` vacíos para ellos, como hoy. Con un filtro de rol o campeón (KAN-102) quedan afuera, porque no se sabe si cumplen. La interfaz (KAN-103) lo avisa junto al filtro: solo aparecen los jugadores con partidas analizadas.

## Alternativas descartadas

- **Reutilizar `participante`**: obliga a crear Perfiles de terceros (ver arriba).
- **Contar a todos los participantes de cada partida descargada**: una partida de Master suele tener a varios jugadores Apex, así que rinde más por pedido. Pero mezcla ventanas distintas por jugador y obliga a guardar qué partida aportó a quién. Se puede revisar con la production key.
- **Champion-Mastery-v4**: no tiene cupo de Match-V5, pero mide puntos acumulados de toda la vida, no lo que se juega hoy, y no dice nada del rol.
- **Calcular al leer, sin guardar**: una página de 100 jugadores costaría 1.100 pedidos por lectura.
- **20 partidas por jugador**: casi el doble de costo para un cambio menor en el top.
