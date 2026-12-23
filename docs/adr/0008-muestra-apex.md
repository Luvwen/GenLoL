# Muestra Apex: Partidas de jugadores Apex para las estadísticas de campeón

Enmienda en parte el [ADR 0006](0006-roles-y-campeones-apex.md) ("no se guarda ninguna partida ni ningún dato de los otros nueve participantes") y el [ADR 0007](0007-estadisticas-de-campeones.md) ("no se llama a Riot para esto"). La implementación es KAN-111.

Las estadísticas de campeón salen de las Partidas de quienes usan GenLoL, que son pocas. El ciclo del Resumen Apex ya descarga hasta 10 partidas ranked por jugador y descarta casi todo. La Muestra Apex guarda de ahí las de Solo/Duo, con sus 10 participantes, y las suma a `GET /campeones/{id}/estadisticas`.

## Fuente y captura

- Los detalles son los que el ciclo ya baja. Primero se guarda el Resumen, como antes, y recién después la muestra: una falla de la muestra no cambia el resultado del ciclo ni suma falla al jugador.
- Entran las de `queueId` 420, sin Remake (misma detección y mismas validaciones que la ingesta) y con 10 participantes válidos. Las que ya están en la muestra se omiten.
- Por cada Partida nueva se pide su cronología (habilidades y compras), a baja prioridad, sin esperas ni reintentos. Sin cupo, un 429, el circuito abierto o la clave inválida cortan las cronologías del ciclo; un 404, un 5xx o una respuesta inválida solo afectan a esa Partida. En todos los casos se guarda sin habilidades ni compras y no se completa después.
- Si no se bajan todos los detalles (corte por falta de cupo o 429, o falla del jugador por un 404, un 5xx o una respuesta inválida), los ya descargados se guardan sin pedir cronologías. El Resumen se comporta como antes: la falla y su backoff no cambian.
- La región es la de la Partida (el prefijo de su id: `LA1_`, `LA2_`, `BR1_`, `NA1_`), no la del jugador del ciclo, y es la que se usa para los tiers y la cronología. Con un prefijo desconocido o de otro cluster, la Partida se omite.
- El guardado espera como mucho 5 segundos un lock; pasado ese tiempo la Partida no entra y la falla se registra.
- El tier es el del snapshot Solo/Duo publicado de la región de la Partida, cruzado por PUUID en memoria; quien no está queda sin tier.
- Una transacción por Partida: entra completa o no entra.

## Disparo

Además del Leaderboard, dispara el ciclo cada pedido válido de estadísticas (también con la respuesta en caché, nunca uno rechazado con 400 o 429), en otro hilo, con un freno en memoria de 10 segundos para no intentar el lease en cada pedido. El lease global de 1 minuto no cambia. **Con `genlol.apex.roles-campeones.habilitado` apagado no hay ciclo y, por lo tanto, tampoco muestra.**

## Cuota

Hasta 21 pedidos a Match-V5 por ciclo (1 de ids, 10 de detalle y 10 de cronología), contra 11 antes. A baja prioridad hay 14 por segundo y 70 cada 120 segundos: si los pedidos salen muy rápido o hay otro consumo, las últimas cronologías se quedan sin cupo y esas Partidas se guardan sin habilidades ni compras.

## Por qué tablas aparte

`participante` exige un Perfil, con PUUID y Riot ID: usarla crearía Perfiles de terceros y ensuciaría el historial, los benchmarks y "Jugaste con". `muestra_partida` y `muestra_participante` (V25) solo tienen lo que usan las estadísticas. Al leer se unen con las Partidas guardadas; si el `riot_id` está en `partida`, cuenta la guardada y la de la muestra no.

## Seudónima, no anónima

No se guarda PUUID, Riot ID, nombre, número de participante de Riot, hora de inicio ni hora de captura; sí el día, el parche y la región. Pero el `riot_id` (id de la Partida) permite pedirle a Riot el detalle y saber quién la jugó.

Se guarda el id y no un hash: los ids de Match-V5 son correlativos por plataforma, así que un hash se revierte probando, y el id en claro es lo que permite no contar dos veces una Partida importada y borrar las de quien pide la baja.

## Topes y tamaño

- `genlol.campeones.muestra.maximo-partidas` (20.000), estricto también con guardados simultáneos (advisory lock en la transacción).
- `genlol.campeones.muestra.maximo-base` (350 MB), contra `pg_database_size`.
- Al llegar a cualquiera no se guarda ni se piden cronologías, sale un aviso en el log y **no se borra nada**.

**Medido** (`MuestraRendimientoIT`, 20.000 Partidas con 18 habilidades y 35 eventos de compra por participante): unos 7.000 bytes por Partida con índices, 132 MB la muestra llena (142 MB la base de prueba, con 8 MB vacía). Con KAN-108, el cálculo completo (conteo por Rol y lectura de las filas del campeón más presente con los cuatro bloques, incluidos los ítems, con 3.000 Partidas guardadas con build además de la muestra; sin la descarga del catálogo) tarda en local unos 560 ms sin filtros (13.000 filas) y menos de 150 ms filtrando por región (3.250 filas).

## Sesgo

La muestra es de Maestro o más (los jugadores del ranking y quienes les tocan en sus partidas) en LAS, LAN, NA y BR, y sigue el orden del ciclo (los mejor posicionados primero). Se suma a las Partidas de usuarios sin ponderar; la respuesta dice cuántas vienen de la muestra (`partidasMuestra`).

## Pick rate, ban rate y baneos (KAN-114)

El pick rate y el ban rate necesitan el total de Partidas y no solo las del campeón, así que se calculan sobre las dos fuentes juntas, con las mismas exclusiones. Heredan el sesgo de arriba: dicen cuánto se elige y se banea en nuestra muestra, no en todo el juego.

- **Un agregado común**: las veces que se jugó cada campeón en cada Rol, el total y los baneos salen de una sola foto por (tier, región), que no depende del campeón pedido. Se guarda 10 minutos en una caché propia donde entran todas las combinaciones, con un solo cálculo en vuelo: pedir ids inventados no lo repite. No hacen falta tablas acumuladas (medido en `MuestraRendimientoIT` con la muestra llena y 3.000 guardadas: unos 170 ms sin filtros y 150 ms por tier). El tope de 2 segundos es por consulta, y son hasta tres. Si falla, el resto de la respuesta sale igual ([ADR 0009](0009-categoria-de-campeon.md)).
- **Con filtro de tier** el pick rate es por participaciones: pocas Partidas tienen a los diez con tier conocido, y "Partidas de Oro" no está definido. Se divide por la décima parte de las participaciones para conservar la escala y se limita a 100. El ban rate no se informa: los baneos son de la Partida.
- **Captura**: desde V26 las Partidas nuevas, importadas o de la muestra, guardan los campeones baneados. Sin backfill: exigiría volver a pedir cada detalle. Por eso el ban rate tiene su propia base, las Partidas con dato, y sin ninguna es nulo, nunca 0.
- **Formato de Riot**: un turno sin baneo se lee tanto con -1 como con 0. El -1 está visto en otros formatos de Riot, pero no se confirmó con un detalle de Match-V5; ninguno de los dos es un campeón.

## Baja de un jugador

No hay PUUID guardado, así que se busca por sus Partidas: con su Riot ID se obtiene el PUUID (account-v1), se listan sus ids (`/lol/match/v5/matches/by-puuid/{puuid}/ids`, paginando) y se borran de `muestra_partida` los que estén (los participantes caen en cascada). Alcanza las Partidas que Riot todavía devuelve. Una Partida borrada puede volver a guardarse si el propio jugador u otro participante del ranking la tienen entre sus últimas partidas; en ese caso se puede volver a pedir la eliminación. Como toda operación que borra, **requiere el OK explícito del usuario y la copia previa** (`scripts/backup-db.sh`).

## Contingencia y rollback

La primera contingencia es el interruptor `genlol.campeones.muestra.habilitado=false` (variable `GENLOL_CAMPEONES_MUESTRA_HABILITADO`): deja de guardar y de pedir cronologías; lo guardado sigue sumando. Quitar las tablas es `db/rollback/revert_V25__muestra_apex.sql` en una migración nueva, con OK del usuario y backup.

## Alternativas descartadas

- **Muestrear todos los tiers con League-v4**: no entra en la cuota de la development key.
- **Guardar la cronología más tarde** para las que quedaron sin ella: exige una cola de pendientes y más pedidos.
- **Borrar las Partidas viejas al llegar al tope**: es un borrado automático; se decide cuando haga falta.
