# Modelo de datos

Postgres (Neon). El esquema lo definen las migraciones Flyway en
`backend/src/main/resources/db/migration`; este documento explica el porqué. Los nombres siguen
`GLOSSARY.md`.

## Diagrama

```mermaid
erDiagram
    region ||--o{ perfil : ""
    region ||--o{ partida : ""
    cola ||--o{ partida : ""
    partida ||--|{ participante : "10 en 5v5"
    perfil ||--o{ participante : ""
    participante ||--o{ participante_item : "hasta 7 slots"
    partida ||--o{ equipo_partida : "uno por equipo"
    participante ||--o{ evaluacion : "una por versión"
    formula_version ||--o{ evaluacion : ""
    formula_version ||--o{ formula_peso : ""
    metrica ||--o{ formula_peso : ""
    evaluacion ||--o{ desglose : "una por métrica"
    metrica ||--o{ desglose : ""
```

## Tablas

| Tabla | Qué guarda | Clave natural |
|---|---|---|
| `region` | Plataformas de Riot y su ruteo regional | `codigo` |
| `rol` | Roles (teamPosition de Riot) | `codigo` |
| `cola` | Colas de Riot; `evaluable` dice si llevan Nota, `jugadores` la cantidad fija | `id` (queueId) |
| `metrica` | Métricas que usa la Fórmula y el Desglose | `codigo` |
| `perfil` | Un Perfil (cuenta de Riot), su última Actualización, desde cuándo puede actualizarse (`actualizable_desde`) e ícono y nivel de Summoner-v4 (`icono_id`, `nivel_invocador`) con la fecha de su última consulta (`invocador_consultado_en`, KAN-56) | `puuid` |
| `partida` | Una Partida: cola, inicio, duración, versión, Remake y cuándo la revisó el backfill de ítems (`items_revisados_en`, KAN-60) y desde cuándo no hay que pedir su build (`build_revisada_en`, KAN-69) y los campeones baneados (`baneos`, KAN-114; nulo = no se sabe) | `riot_id` |
| `participante` | Lo que hizo un Perfil en una Partida: Rol, campeón, stats, Abandono y los valores de los 7 rasgos de estilo (`rasgo_*`, nulos si faltan datos o en Partidas anteriores a V8); hechizos, runa principal, estilo secundario y nivel de campeón (KAN-45, nulos en Partidas anteriores a V12); daño recibido, centinelas colocadas, destruidas y de control, y nivel de invocador en esa Partida (KAN-79, nulos en Partidas anteriores a V19) | `(partida_id, perfil_id)` |
| `participante_item` | Ítems de un Participante, uno por slot ocupado (0-5 ítems, 6 baratija; KAN-45) | `(participante_id, slot)` |
| `participante_build` | Build de un Participante: runas completas, compras y ventas con su segundo, y habilidades por nivel (KAN-69) | `participante_id` |
| `equipo_partida` | Objetivos de cada equipo en una Partida: torres, inhibidores, dragones, heraldos y barones (KAN-45) | `(partida_id, equipo)` |
| `formula_version` | Versiones de la Fórmula; a lo sumo una vigente | `codigo` |
| `formula_peso` | Peso de cada Métrica por Rol en una versión | `(versión, rol, métrica)` |
| `evaluacion` | Nota y Puesto de un Participante con una versión | `(participante, versión)` |
| `desglose` | Valor del jugador vs. referencia (promedio de los otros evaluados), por Métrica de la Nota | `(participante, versión, métrica)` |
| `rasgo` | Catálogo de los rasgos de estilo de juego | `codigo` |
| `temporada` | Catálogo de temporadas de ranked con inicio y fin; la que no tiene fin es la vigente (a lo sumo una) | `codigo` |
| `tier` | Tiers de Riot en orden (`orden`) y si tienen divisiones | `codigo` |
| `rango_registro` | Historial de rango de un Perfil buscado por cola: tier, división, LP, victorias y derrotas. Se inserta solo si algo cambió respecto del último registro de esa cola | `id` (serie por `(perfil_id, cola_id, registrado_en)`) |
| `rasgo_media` | Suma y cantidad de cada rasgo por campeón y Rol (media = suma / cantidad); se actualiza al guardar cada Partida, en la misma transacción | `(campeon_id, rol_codigo, rasgo_codigo)` |
| `apex_snapshot` | Una foto del Apex de una región y cola: cuándo se creó y cuántas entradas tiene (KAN-89). Solo se conserva la publicada | `id` |
| `apex_entrada` | Un jugador de un snapshot Apex: PUUID, tier, LP, división, victorias, derrotas y banderas de Riot (KAN-89) | `(snapshot_id, puuid)` |
| `apex_estado` | Por región y cola: snapshot publicado, cuándo se actualizó y el control del refresco (toma, fallas, próximo intento; KAN-89) | `(region_codigo, cola_id)` |
| `apex_jugador` | Riot ID (`nombre_juego`, `etiqueta`) e ícono de un jugador Apex por PUUID, con la fecha de la última consulta y el backoff por fallas (KAN-90). Vive aparte de `apex_entrada`: publicar un snapshot borra las entradas viejas y esto se reutiliza | `puuid` |
| `apex_resumen` | Resumen Apex de un jugador por PUUID (FK a `apex_jugador`, `ON DELETE CASCADE`): roles y campeones más jugados de sus últimas 10 partidas ranked, partidas analizadas, fecha del cálculo y backoff propio por fallas (KAN-101) | `puuid` |
| `apex_resumen_estado` | Una sola fila: lease global del ciclo del Resumen Apex y turno de la región que empieza el próximo ciclo (KAN-101) | `id` (siempre 1) |
| `muestra_partida` | Muestra Apex: una Partida de Solo/Duo descargada por el ciclo del Resumen Apex: id de Riot, región, día, parche y campeones baneados (`baneos`, KAN-114; nulo = no se sabe). Sin hora (KAN-111) | `riot_id` |
| `muestra_participante` | Muestra Apex: campeón, Rol, resultado, tier, hechizos, runas, habilidades y compras de cada uno de los 10. Sin PUUID, Riot ID ni nombre (FK a `muestra_partida`, `ON DELETE CASCADE`) | `(muestra_partida_id, campeon_id)` |
| `benchmark_tier_rol` | Suma y cantidad de cada Métrica de la Nota por tier y Rol (promedio = suma / cantidad); se acumula al guardar cada Partida, en la misma transacción (KAN-81) | `(tier_codigo, rol_codigo, metrica_codigo)` |
| `benchmark_rol` | Lo mismo por Rol, sin importar el tier (todos los Participantes elegibles): respaldo cuando el tier tiene pocas muestras (KAN-81) | `(rol_codigo, metrica_codigo)` |
| `benchmark_partida` | Marcador de idempotencia: las Partidas ya acumuladas en los benchmarks, para no contarlas dos veces (KAN-81) | `partida_id` |

## Decisiones

- **Normalización (3FN).** Cada dato vive en un solo lugar. No se guarda nada derivable:
  - *Partida marcada* sale de los Participantes (vista `partida_estado`), no es una columna.
  - KDA, oro/min, % de daño, etc. se calculan desde las stats crudas de `participante`.
  - La diferencia del Desglose es `valor - referencia`.
- **Claves sustitutas + claves naturales únicas.** `perfil`, `partida` y `participante` usan `bigint`
  identity como PK, y la clave de Riot queda con `UNIQUE`: reimportar una Partida falla en lugar de
  duplicarla, y las FK no dependen de formatos de Riot.
- **Perfil por `puuid`.** El Riot ID (`nombre_juego#etiqueta`) puede cambiar; el `puuid` no. El
  `puuid` es global en Riot (no depende de la región), así que es único solo: si la cuenta se
  transfiere, se actualiza `region_codigo` en lugar de crear otro Perfil. El Riot ID se guarda para
  mostrar y buscar (índice sin distinguir mayúsculas).
  - **Ojo:** el PUUID que devuelve la API está cifrado por clave de Riot. Al pasar de la development
    key a la production key los PUUID guardados pueden no coincidir: habrá que remapearlos (por
    Riot ID) o reimportar.
- **Una Evaluación por versión de la Fórmula** ([ADR 0002](adr/0002-recalcular-notas-al-cambiar-formula.md)).
  Recalcular inserta las Evaluaciones de la versión nueva; las anteriores se conservan hasta que se
  decida limpiarlas (borrado = consultar al usuario).
- **Integridad en la base, no solo en el código.**
  - `CHECK` en rangos (Nota 0–10, stats ≥ 0) y Rol por FK al catálogo `rol`.
  - El Puesto va de 1 a la cantidad de Participantes de la Partida (10, o 16 en Arena): trigger diferido
    al guardar la Evaluación. Que no se repita dentro de una Partida y versión lo garantiza el cálculo
    de la evaluación (KAN-16), que escribe todos los Puestos de la Partida juntos.
  - Un Abandono puede tener `segundo_salida`; quien no abandonó, no.
  - Una Partida de una cola con cantidad fija (5v5 = 10, Arena = 16) debe tener exactamente esa
    cantidad de Participantes: triggers diferidos lo verifican al confirmar la transacción, cuando
    cambian los Participantes (incluida la Partida de origen si uno se mueve) y cuando se crea la
    Partida o cambia su cola.
  - Índice parcial único: a lo sumo una versión de la Fórmula vigente.
- **Borrado.** Borrar una Partida arrastra sus Participantes, Evaluaciones y Desgloses (`ON DELETE
  CASCADE`): es la unidad de la retención. Un Perfil con Participaciones no se puede borrar: primero
  se purgan sus Partidas (que también son de otros jugadores). Índices por fecha para purgar:
  `partida.inicio` y `perfil.ultima_actualizacion`.
- **Retención (KAN-26).** Sin plazo fijo, como op.gg (u.gg no publica una política legible): Perfiles y Partidas se guardan mientras
  el servicio los use. Se borran a pedido del titular (contacto de la política de privacidad) o al
  llegar la lista GDPR de Riot. Hoy es un borrado manual, con OK del usuario; no hay lista de
  exclusión, así que los datos pueden volver a entrar al importar Partidas compartidas.
- **Roles.** Flyway migra con el rol dueño del esquema (`DB_MIGRATIONS_USERNAME`) y la app se
  conecta con uno solo de datos (`DB_USERNAME`), que no puede crear, alterar, borrar ni vaciar
  tablas. `V3__permisos_app.sql` le da los permisos; cómo crear el rol está en `docs/setup.md`.
  Cualquier borrado lo confirma el usuario antes (ver `claude.md`).

## Ingesta (cómo llegan los datos de Riot)

`ImportacionService` (KAN-13) importa las últimas 20 Partidas en la primera búsqueda de un Perfil.

- **Una transacción por Partida**: se guarda entera (con sus Participantes) o no se guarda. Si Riot
  falla a mitad, quedan las Partidas completas y el Perfil sin `ultima_actualizacion`; la próxima
  búsqueda completa lo que falta. Un Perfil con `ultima_actualizacion` no se reimporta (traer
  Partidas nuevas es la Actualización, KAN-14).
- **Idempotente y concurrente**: `partida.riot_id` con `ON CONFLICT DO NOTHING`; los Perfiles de
  los Participantes con un upsert que siempre devuelve el id, en orden de PUUID (sin deadlocks).
  Un error transitorio al guardar una Partida se reintenta una vez. Dos búsquedas simultáneas del
  mismo Perfil comparten una sola importación. `actualizado_en` cambia solo si cambian datos (V4).
- **Datos de Riot no confiables**: se validan antes de guardar (id pedido = id recibido, PUUIDs
  válidos y sin repetir, valores no negativos). Una Partida que no cierra se descarta entera.
- **Abandono**: Riot no da una marca confiable de AFK en Match-v5. Se toma como Abandono a quien
  jugó menos del 75 % de la duración (`timePlayed`), es decir, estuvo fuera más del 25 %. En un
  Remake no hay Abandonos. **Limitación**: detecta a quien se va y no vuelve; no a quien se
  desconecta un rato y reconecta, ni al que queda AFK en base sin desconectarse.
- **Otros Perfiles**: los demás Participantes se crean como Perfiles con el Riot ID que trae la
  Partida; si ya existen, no se pisa (la Partida puede ser vieja).
- **Partida sin detalle**: si Riot la lista pero responde 404 al pedir el detalle, se omite y la
  importación sigue (si no, el Perfil quedaría reintentando para siempre).
- **Bots y colas nuevas**: los bots (Coop vs IA) no se guardan. Una cola que el catálogo no
  conoce se agrega como no evaluable.
- **Cuota**: una importación son ~43 llamadas a Riot (dos por Partida desde KAN-69). Con la development key (100 cada 2 min)
  entran ~2 Perfiles nuevos cada 2 minutos; hay como mucho 2 importaciones en paralelo y los
  Riot ID inexistentes se recuerdan 5 minutos. El cupo y la deduplicación son por instancia de la
  API (en dev hay una). Los límites por IP van en KAN-25.

### Actualización a demanda (KAN-14)

`POST /perfiles/{región}/{Nombre-TAG}/actualizar` (`ActualizacionService`). Sin jobs ni workers:
todo ocurre dentro de la petición.

- **Solo Perfiles importados**: se buscan por Riot ID y región en la base, sin distinguir
  mayúsculas y sin llamar a Riot. Un Perfil que solo aparece como Participante (o cuya importación
  inicial se cortó) da 404: se completa buscándolo, que valida la cuenta en Riot. El Riot ID va en
  la ruta como `Nombre-TAG`.
- **Cooldown en la base** (`perfil.actualizable_desde`, V5): la reserva es un `UPDATE ... WHERE
  actualizable_desde <= now()`; entre peticiones simultáneas pasa una sola y el resto recibe 429
  con `Retry-After`. Usa la hora de la base y sobrevive a reinicios. Éxito → 5 min (la
  importación inicial también lo arranca); fallo → 1 min.
- **Qué trae**: de las últimas 20 Partidas del Perfil, las que no están guardadas, con las mismas
  garantías y el mismo cupo que la importación inicial. No se filtra por fecha (`startTime`): la
  Partida más nueva guardada puede haber entrado por un compañero, o una Actualización cortada
  puede haber guardado solo las más nuevas; comparar contra lo guardado completa esos huecos.
  **Límite conocido**: si se jugaron más de 20 Partidas desde la última Actualización, las más
  viejas no se importan.
- **Tope global**: 10 Actualizaciones por minuto por instancia (el cooldown es por Perfil y no
  frena a quien recorre muchos). Un rechazo por saturación propia (tope o cupo de importaciones
  lleno) devuelve la reserva: no consume el cooldown del Perfil.
- **Errores**: problem+json con mensajes genéricos para todo (también 405 y 500). 400 región o
  Riot ID inválidos, 404, 429, 502 si falla Riot, 503 si falla la base o está todo ocupado.

## Evaluación (Nota y Puesto)

`MotorDeEvaluacion` (KAN-16, KAN-17) es puro: la misma Partida con la misma versión de la Fórmula
da siempre la misma Nota y el mismo Puesto. `EvaluacionService` lo corre dentro de la transacción
que guarda cada Partida, así no quedan Partidas evaluables sin Evaluación. Volver a evaluar con la
misma versión reemplaza Nota y Puesto (upsert). Solo se evalúan las Partidas que se guardan
desde V6: las anteriores (en dev no había ninguna al aplicarla) y el cambio de versión de la
Fórmula los cubre el recálculo masivo (KAN-19, ADR 0002).

- **Fórmula v1** (V6): pesos por Rol validados por el usuario; cada Rol suma 100. "Oro/CS" reparte
  su peso 50/50 entre oro/min y CS/min. Un Participante sin Rol usa el promedio de los 5 Roles.
- **Vigente hoy: v1** (V18, KAN-76): un jugador promedio saca 5, y la curva suave de v2 lo subía a
  6,38. V18 baja v2 y vuelve a marcar v1 vigente; al arrancar se completan las Partidas que le
  falten y pasa a ser la de lectura. v2 queda con sus Evaluaciones y su curva. Rollback: una
  migración nueva `V<n>__revert_nota_promedio_cinco.sql` que devuelva v2 vigente (primero bajar v1).
- **Fórmula v2** (V16, KAN-67; no vigente desde V18): los pesos de v1 con la curva `SUAVE`
  (`formula_version.curva`; v1 es `LINEAL`). Con `x` = Nota que sale de los pesos: hasta 7,6 vale `x × 9,7 / 7,6`; de ahí en más,
  `9,7 + (x − 7,6) × 0,125`. Ejemplos: 5 → 6,38; 7 → 8,93; 7,6 → 9,70; 8,8 → 9,85; 10 → 10. No es la
  etapa v2 de evaluación (contra pares, ADR 0001): se sigue comparando contra la Partida.
- **Métricas**: KDA = (K + A) / máx(muertes, 1); participación en kills = (K + A) / kills del
  equipo; % de daño = daño / daño del equipo; oro/min y CS/min; visión; objetivos = daño a
  objetivos. Ninguna división da NaN (denominador 0 → 0).
- **Normalización vs promedio acotado** (decisión 2026-12-06): cada Métrica se divide por el
  promedio de los Participantes evaluados. El promedio vale 0,5, el doble o más vale 1 y 0 vale
  0; si el promedio es 0, vale 0,5 para todos. Nota = 10 × Σ peso × puntaje, a 2 decimales, pasada
  por la curva de la Fórmula.
- **Sin Nota**: Remake y colas no evaluables no tienen Evaluación. Quien abandonó tiene
  Evaluación sin Nota (solo Puesto) y no cuenta en el promedio; la Partida queda marcada
  (`partida_estado`).
- **Desglose** (KAN-18): por cada Participante con Nota y cada Métrica de la Fórmula, el valor del
  jugador y la referencia, que es el promedio de los otros evaluados de la Partida (0 si no hay
  otros). Se guarda con la Evaluación, en la misma transacción; quien abandonó no tiene Desglose.
  Los valores se acotan a lo que entra en `numeric(12,4)`. La columna `clasificacion` (V1) queda
  sin uso: las Fortalezas y Puntos débiles pasaron a ser rasgos de estilo de juego, comparados
  con la media del personaje y Rol y desligados de la Nota (épica de rasgos, 2026-12-06).
- **Puesto**: por Nota descendente, antes de la curva (dos Notas altas que la curva redondea a lo
  mismo conservan su Puesto); empate → mayor % de daño, luego menor id de Participante.
  Después los Abandonos: quien se fue antes queda más abajo (sin dato de salida, último).

### Recálculo al cambiar la Fórmula (KAN-19)

- **Cómo se publica una versión**: con una migración que inserta la versión y sus pesos y la marca
  vigente. Al arrancar, la API recalcula en segundo plano, sin worker ni scheduler (ADR 0004).
- **Qué hace**: busca las Partidas evaluables sin Evaluación con la versión vigente y las recorre por
  lotes (`genlol.evaluacion.recalculo.lote`, con una pausa entre lotes). Cada Partida se evalúa en
  su propia transacción y recalcula Nota, Puesto y Desglose. Loguea el progreso (procesadas/total),
  sin datos de jugadores.
- **Reanudable e idempotente**: si se corta, el próximo arranque sigue con las que faltan; las ya
  recalculadas no se tocan. Repetir no cambia nada (upsert).
- **Fallos pasajeros**: si al terminar una pasada quedan pendientes (una Partida falló, o llegó una
  evaluada solo con la versión anterior), se repite hasta 3 pasadas con espera creciente. Si aun así
  quedan, la versión no se publica y se retoma en el próximo arranque. Al apagar la API corta entre
  Partidas.
- **Lectura sin mezclas**: `formula_version.recalculada_en` (V7) marca las versiones completas. Las
  Notas se leen con la **versión de lectura**, la recalculada más reciente. La vigente pasa a ser
  la de lectura recién cuando no queda ninguna Partida pendiente. Mientras tanto, una Partida
  nueva se evalúa con las dos versiones. La API de lectura (KAN-20) tiene que filtrar por esta
  versión.
- **Volver atrás**: marcar vigente una versión anterior y desplegar; se completan las Partidas que
  le falten y vuelve a ser la de lectura. Las Evaluaciones viejas se conservan (ADR 0002).
  Es lo que hizo V18 (KAN-76): v1 vigente de nuevo, v2 conservada. Para volver a v2, otra migración.
- **Límite**: supone una sola instancia de la API (dev en Render). Con varias, dos recálculos
  harían trabajo repetido pero inocuo (upsert).
  - En un deploy sin corte, la instancia vieja convive unos segundos con la nueva: puede guardar
    Partidas evaluadas solo con la versión que tenía cacheada (hasta 1 minuto). Si no tienen la
    nueva, el reintento por pasadas las completa. Si no tienen la de lectura, se leen sin Nota
    hasta que el recálculo termine.
  - El código anterior a KAN-67 no conoce la curva: si ve v2 vigente, guarda con v2 la Nota sin
    curva, y el recálculo no la rehace porque esa Partida ya tiene v2. Puede pasar en la convivencia
    de ese despliegue, y también si se vuelve a la imagen anterior desde Render. Por eso **volver
    atrás es con una migración, nunca con el rollback de imagen**.
    - Detectarlo: Partidas con Evaluaciones de v2 cuyo `calculada_en` cae entre que corrió V16
      (`creada_en` de v2) y que se apagó la instancia vieja. Si la Partida también tiene v1, se
      confirma porque las dos Notas son iguales (salvo en los extremos, la curva siempre la sube).
    - Repararlo: borrar las Evaluaciones de v2 de esas Partidas, de los 10 Participantes (el Desglose
      cae en cascada), y reiniciar la API, que las recalcula. Es un borrado: copia de seguridad y OK
      del usuario antes.
  - Hoy cada Evaluación y fila de Desglose es un INSERT suelto: antes de recalcular un volumen
    grande conviene pasarlos a batch.

## Cambios futuros

- Todo cambio de esquema es una migración nueva `V<n>__<descripcion>.sql`; las aplicadas no se
  editan (Flyway valida su checksum al arrancar).
- Hibernate corre con `ddl-auto: validate`: si una entidad no coincide con el esquema, la app no
  arranca. Así el código y la base no se desalinean en silencio.
- Agregar una métrica, una cola o una región es un `INSERT` en su catálogo, sin cambiar tablas.
- Cambios incompatibles (renombrar o quitar columnas) se hacen en dos pasos: agregar lo nuevo y
  migrar datos; quitar lo viejo en una migración posterior, con OK del usuario.
- Flyway corre con `clean-disabled: true`: la app nunca puede vaciar la base.

## Copia de seguridad

`scripts/backup-db.sh` hace un `pg_dump` (formato custom) de la base del `.env` usando Docker, con
el rol de migraciones (o `DB_USERNAME` si no está definido), y lo guarda en `~/GenLoL-backups` (fuera del repo, que es público). Se corre en cada chat nuevo antes de
la primera interacción con la base. Restaurar: `pg_restore --clean --no-owner -d <url> <archivo>`
(reemplaza datos: requiere OK del usuario). Neon corre Postgres 18: la imagen del `pg_dump` y la de
los tests usan la misma versión mayor (`pg_dump` tiene que ser igual o más nuevo que el servidor).

## Rasgos de estilo (KAN-28, KAN-29)

- Los valores por Participante viven en `participante.rasgo_*` (V8). La referencia por campeón y
  Rol vive en `rasgo_media` (V9): un upsert atómico de suma y cantidad al guardar cada Partida
  (solo colas evaluables, sin Remake ni Abandono, con Rol y con valor). Así la lectura nunca agrega
  sobre toda la base.
- La clasificación (Fortaleza o Punto débil, ±30 %, muestra mínima de 10) se calcula al leer y no
  se guarda, porque la media cambia a medida que crece la base.
- **Retención**: `rasgo_media` es un acumulado. Si se borran Partidas (purga por antigüedad, KAN-26),
  hay que restar sus valores en la misma transacción o recalcular la tabla desde `participante`;
  si no, la media queda con datos de Partidas que ya no están.

## Benchmarks por tier y Rol (KAN-81)

- **Qué guarda**: el promedio de las 7 Métricas de la Nota (KDA, participación en kills, % de daño, oro/min, CS/min, visión, objetivos) por tier y Rol (`benchmark_tier_rol`) y por Rol solo (`benchmark_rol`), como suma y cantidad (V22). Las fórmulas de cada Métrica son las del motor de la Nota (`CalculoMetricas`); no se duplican.
- **Cuándo se suma**: al guardar cada Partida, en la misma transacción que la Nota y los rasgos (`BenchmarkService.acumular`). Upserts en orden de clave (tier, Rol, Métrica) para que dos importaciones simultáneas no se traben.
- **Tier del Participante**: el último `rango_registro` del Perfil en la cola de la Partida con `registrado_en <= inicio` de la Partida; si no hay uno previo, el último de esa cola (el rango actual); si no hay ninguno, sin tier. Sin tier suma solo a `benchmark_rol`. Solo los Perfiles buscados tienen `rango_registro`; en la primera importación de un Perfil el rango se registra antes de guardar sus Partidas, así que ya cuentan con su tier.
- **Exclusiones**: cola no evaluable, Remake, Abandono y Rol nulo. Un valor no finito (NaN, infinito) se descarta.
- **Consulta** (`BenchmarkService.consultar`, sin endpoint público): con tier y al menos 10 muestras de ese tier y Rol, el promedio del tier; si no, el del Rol (`respaldo = true`). Los parámetros son enums (`Tier`, `Rol`, `Metrica`).
- **Idempotencia**: `benchmark_partida` marca cada Partida procesada (también las no elegibles, sin sumar). Reimportar o correr el backfill no cuenta dos veces.
- **Backfill** de las Partidas anteriores: `--comando=benchmark` del perfil `backfill` (mismos `--dry-run`, `--max`, `--backup` y `--confirmar`; sin llamadas a Riot; una transacción por Partida; reanudable; comparte el bloqueo con los otros backfills).
- **Rollback**: `db/rollback/revert_V22__benchmarks_tier_rol.sql` borra las tres tablas (requiere OK explícito y copia de seguridad previa); se reconstruyen con el backfill.
- **Retención**: igual que `rasgo_media`, son acumulados. Si se borran Partidas (purga por antigüedad, KAN-26), hay que restar sus valores en la misma transacción o recalcular las tablas; si no, el promedio queda con datos de Partidas que ya no están.

## Rango y temporadas (KAN-39)

- **Solo Perfiles buscados**: League-v4 se consulta una vez por búsqueda que importa el Perfil y una vez por Actualización, dentro de la misma reserva o deduplicación. Los demás Participantes nunca generan llamadas.
- **Cuándo se registra** (KAN-78): una llamada a League-v4 por búsqueda de un Perfil nuevo o por Actualización, nunca más. Se registra al terminar la importación aunque no haya Partidas nuevas (la dedupe evita el duplicado y mantiene fresco el último rango). Si la importación se corta a mitad con Partidas ya guardadas, el rango se registra antes de propagar el error, para que esas Partidas tengan su snapshot de LP. Si League-v4 falla, la importación sigue.
- **Sin duplicados**: `rango_registro` recibe una fila nueva solo si tier, división, LP, victorias o derrotas cambiaron respecto del último registro de esa cola.
- **Rango final derivado (3FN)**: el rango final de una temporada es el último registro antes de su `fin`. No hay columna que lo guarde.
- **Catálogo de temporadas**: se carga y se mantiene con migraciones.
  - GenLoL registra rangos desde V11, así que el catálogo empieza en la temporada en curso: 2026-S3, desde el 29/07/2026. La fuente está en la migración.
  - Riot todavía no publicó el cierre de esa temporada, así que queda sin `fin`. Cuando lo anuncie, una migración nueva la cierra y agrega la siguiente.
- **Retención**: igual que el resto de los datos del Perfil, sin plazo fijo (ver "Retención (KAN-26)"). Borrar un Perfil incluye sus filas de `rango_registro`, y siempre se hace con OK del usuario.
- **Ícono y nivel** (KAN-56, reemplaza la decisión de KAN-37 de tomarlos de Match-v5): se piden a Summoner-v4 por PUUID al buscar o actualizar, como máximo una vez cada 10 minutos por Perfil (`invocador_consultado_en`, V14, se marca antes de llamar). Un valor faltante o fuera de rango no pisa el guardado (`COALESCE`); si Riot falla, queda el anterior.

## Rangos de terceros (KAN-79)

- **Reemplaza la decisión "sin rango de terceros"** de KAN-44 y KAN-37 (y la regla "los demás Participantes nunca generan llamadas" de la sección anterior): el rango de los Participantes de una Partida se consulta a League-v4 **solo bajo demanda**, con `GET /partidas/{id}/rangos` (ver `api-lectura.md`).
- **Qué se guarda**: lo obtenido se registra en `rango_registro` con la misma deduplicación que las búsquedas (una fila solo si algo cambió). `registrado_en < 1 h` hace de caché persistente: un rango reciente no se vuelve a pedir. Como la deduplicación no inserta cuando nada cambió, ese registro puede ser más viejo que el último dato real; la caché en memoria por PUUID (1 h) cubre ese hueco dentro de la misma instancia.
- **Retención y borrado**: igual que el resto de `rango_registro` (ver "Retención (KAN-26)"): las filas de terceros se borran con su Perfil, siempre con OK del usuario.

## Datos para la pestaña Equipos (V19, KAN-79)

- **Columnas nuevas en `participante`** (todas nulables; nulo = Partida vieja o dato que Riot no mandó o no cerraba): `dano_recibido` (`totalDamageTaken`), `centinelas_colocadas` (`wardsPlaced`), `centinelas_destruidas` (`wardsKilled`), `centinelas_control` (`detectorWardsPlaced`: las centinelas de control colocadas) y `nivel_invocador` (`summonerLevel` del Participante en esa Partida; no es el nivel actual de `perfil.nivel_invocador`). Cada una tiene `CHECK` de no negativa; el nivel, entre 1 y 10000.
- **Solo hacia adelante**: las Partidas guardadas antes de V19 quedan en nulo, sin backfill en esta tarjeta. Un backfill futuro puede completarlas desde Match-V5 (un pedido por Partida, reanudable y que solo agrega con `COALESCE`), siguiendo el patrón de `docs/backfill-build.md`.
- **Oro total del equipo**: no se guarda; se suma al leer desde `participante.oro` (3FN). Lo mismo K/D/A y CS por minuto, que se calculan en el frontend.
- **Rollback**: una migración compensatoria `V<n>__revert_participante_equipos.sql` que haga `ALTER TABLE participante DROP COLUMN` de las cinco columnas. Borra datos: requiere el OK explícito del usuario y la copia de seguridad previa (`scripts/backup-db.sh`). No se aplica sin ese OK.

## Ítems, hechizos, runas y objetivos (KAN-45)

- **Backfill (KAN-60)**: V12 llegó sin backfill y las Partidas guardadas antes quedaron con nulos y sin filas en `participante_item` ni `equipo_partida`. KAN-60 reemplaza esa decisión con un comando manual (`docs/backfill-items.md`) que completa ítems, runas, hechizos y nivel de campeón desde Match-V5. Solo agrega: `INSERT … ON CONFLICT DO NOTHING` en los ítems y `COALESCE` en las columnas. `partida.items_revisados_en` (V15) marca las ya revisadas: completadas o que Riot ya no tiene. `equipo_partida` no se completa.
- **Slot vacío**: Riot manda `0` en un slot sin ítem. Ese slot no tiene fila en `participante_item`. El slot 6 es la baratija.
- **Runas**: se guardan la runa clave del estilo principal (`runa_principal`, primera selección del primer estilo) y el estilo secundario (`estilo_secundario`). Una Partida sin `perks` (Remake) queda sin runas.
- **Resultado y kills del equipo derivados (3FN)**: `equipo_partida` guarda solo los objetivos. Quién ganó y las kills del equipo salen de sus Participantes, que ya los tienen.
- **Datos de Riot no confiables**: cada valor nuevo se lee como entero acotado (ids de 1 a 99999, nivel de 1 a 30, conteos de 0 a 1000, a lo sumo 4 estilos, 6 selecciones y 16 equipos). Un valor que falta, no es entero o está fuera de rango queda vacío y no invalida la Partida. Los mismos topes están como `CHECK` en la base.
- **Borrado**: `participante_item` se borra con su Participante y `equipo_partida` con su Partida (`ON DELETE CASCADE`), así que borrar una Partida o los Participantes de un Perfil arrastra sus ítems. Todo borrado real se hace con OK del usuario.
- **Limitación conocida (Arena)**: los ítems de Arena (cola 1700) usan ids de 6 cifras y quedan fuera del tope de 99999, así que esas Partidas se guardan sin ítems. Arena no es evaluable y el historial v2 no la muestra; si hiciera falta, una migración nueva sube el tope en el código y en el `CHECK`.
- **Volumen**: una Partida suma hasta 70 filas en `participante_item` (10 jugadores por 7 slots) y 2 en `equipo_partida`. Son filas de pocos bytes: unos 5 KB por Partida con índices, frente a los ~0,5 GB de Neon Free. Conviene revisarlo con `pg_total_relation_size` cuando la base crezca.

## Build (KAN-69)

- **Excepción a la 1FN, a propósito**: `participante_build` tiene una fila por Participante y guarda las listas como arrays. Con una fila por evento serían unas 600 filas por Partida y la base es gratuita ([ADR 0004](adr/0004-infraestructura-sin-costo.md)). Los arrays se leen y escriben siempre enteros y ningún evento se consulta suelto. Los `CHECK` limitan tamaños y valores, y exigen que los tres arrays de eventos midan lo mismo.
- **Redundancia conocida**: la primera de `runas_principales` es la misma que `participante.runa_principal`, que usa el historial. El estilo secundario no se repite.
- **Origen**: las runas salen del detalle que ya se pedía. Las compras y las habilidades salen de la cronología (`/timeline`), una llamada más por Partida nueva.
- **Si la cronología falla**, la Partida se guarda igual, sin orden y con `build_revisada_en` nulo. Con Riot caído o la cuota agotada no se piden más cronologías en esa importación. Si Riot rechaza la key, la importación se corta en la Partida siguiente, como siempre. Una respuesta de más de 8 MB se descarta sin terminar de leerla.
- **Nulo no es vacío**: una lista nula es "sin dato"; una vacía, "no hubo". Un valor inválido deja nula solo su lista, porque con un hueco el orden sería falso.
- **Deshacer**: un `ITEM_UNDO` quita la última compra de `beforeId` o, si es 0, la última venta de `afterId`. Si Riot no dice qué ítem fue (los dos en 0) o no está, quita el último movimiento. Riot no documenta estos campos: la regla se comprobó con 5 Partidas reales, donde los 49 casos deshacen el último movimiento.
- **Partidas viejas**: quedan sin fila hasta correr `docs/backfill-build.md`.

## Duos probables (KAN-46)

- **Derivados, sin columnas**: dos jugadores del mismo equipo en una Partida son duo probable si jugaron juntos, en el mismo equipo, 2 o más Partidas guardadas. Se calcula al leer el historial y solo para los jugadores de la página pedida.
- **Índice**: V13 agrega `participante (partida_id, equipo)` para buscar los compañeros de equipo de una Partida. El conteo de Partidas juntos usa `participante (perfil_id)` y la clave única `(partida_id, perfil_id)`, y corta en 2.

## Snapshot Apex (V20, KAN-89)

- **Qué es**: Challenger, Grandmaster y Master de Solo/Duo (420) y Flex (440) de LAS, LAN, NA y BR, de League-v4. Se refresca a demanda con un TTL de 1 h, sin worker ni cron (ADR 0005).
- **Tablas**: `apex_snapshot` (una foto por región y cola), `apex_entrada` (hasta ~13.000 por foto; `ON DELETE CASCADE` desde el snapshot; `tier_codigo` referencia `tier`) y `apex_estado` (una fila por región y cola, sembrada en V20: 4 regiones × 2 colas).
- **Cruce Solo/Flex**: por `puuid`, al leer (`FULL OUTER JOIN` de los dos snapshots publicados). El jugador ausente de una cola queda en nulo en esa cola.
- **Publicación atómica y purga automática** (autorizada por el usuario en KAN-89): al publicar un snapshot nuevo, en la misma transacción se actualiza `apex_estado` y se borran los snapshots anteriores de esa región y cola. Solo se conserva el publicado: con ~40.000 filas por refresco, guardar una copia por hora llenaría Neon Free en pocos días. Si la publicación falla, el anterior queda intacto.
- **Control del refresco**: `refresco_tomado_en` (lease de 5 min) evita refrescos simultáneos; `fallas_consecutivas` y `proximo_intento_en` aplican un backoff exponencial (1 a 30 min) tras una falla, sin tocar lo publicado.
- **Privacidad**: guarda PUUID de jugadores públicos del Apex; no se loguean.
- **Rollback**: el script `backend/src/main/resources/db/rollback/revert_V20__snapshot_apex.sql` (fuera de `db/migration`, Flyway no lo aplica solo) elimina las tres tablas. Borra datos: requiere el OK explícito del usuario y la copia de seguridad previa (`scripts/backup-db.sh`); se copia a una migración nueva `V<n>__revert_snapshot_apex.sql` para aplicarlo.

## Enriquecimiento de jugadores Apex (V21, KAN-90)

- **Qué es**: las listas de League-v4 solo traen PUUID. Se completan de a poco el Riot ID (account-v1 por PUUID) y el ícono (summoner-v4), por lotes y del mejor al peor posicionado (tier y LP). Sin worker ni cron: lo dispara la lectura del snapshot (`ApexSnapshotService.leer`), nunca un parámetro del cliente (ADR 0005).
- **`apex_jugador`**: una fila por PUUID (sin FK a `apex_entrada`, porque esas filas se borran al publicar). `nombre_juego`, `etiqueta` e `icono_id` son nulos hasta tener un dato válido; `icono_id` tiene el mismo rango que `perfil.icono_id` (0 a 100000). Un valor inválido o faltante nunca pisa uno guardado. `consultado_en` marca la última consulta completa (Riot ID e ícono) y vence a los 7 días; `fallas` y `proximo_intento_en` aplican un backoff por jugador (10 min × 2^fallas, tope 24 h) tras un 404 u otra respuesta inservible.
- **Lease del ciclo**: `apex_estado.enriquecimiento_tomado_en`, tomado con un `UPDATE` atómico (solo con snapshot publicado). No se suelta al terminar: es también el intervalo mínimo entre ciclos (2 min) de esa región y cola.
- **Tope y cupo**: máximo 10 jugadores por ciclo (hasta 20 llamadas), siempre por el cupo de baja prioridad del cliente de Riot: sin cupo, un 429 o un Riot caído cortan el ciclo sin marcar falla y el siguiente retoma los pendientes.
- **Filas huérfanas**: un jugador que sale del Apex conserva su fila (no se purga automáticamente). Borrarlas requiere el OK explícito del usuario.
- **Lectura**: `JugadorApex` trae `nombreJuego`, `etiqueta` e `iconoId` (nulos = la interfaz usa un marcador de posición) con un `LEFT JOIN` a `apex_jugador`. El endpoint `GET /leaderboard?cola=solo|flex&region=<código>&pagina=<n>` (KAN-91) lo sirve en páginas fijas de 100 jugadores (página 0 a 999), del mejor al peor por tier y LP de la cola pedida (desempate por región y PUUID), con la entrada de la otra cola de la misma región y sin exponer el PUUID. Sin `region` mezcla las cuatro; `actualizadoEn` es la publicación más antigua de la cola entre las regiones incluidas. Dispara el refresco y el enriquecimiento como `leer`. Tope por IP propio (`genlol.limites.leaderboard`, 20 por ventana) además del general.
- **Rollback**: el script `backend/src/main/resources/db/rollback/revert_V21__apex_jugador.sql` (fuera de `db/migration`) elimina la tabla y la columna. Borra datos: requiere el OK explícito del usuario y la copia de seguridad previa (`scripts/backup-db.sh`).

## Resumen Apex: roles y campeones (V23, KAN-101)

- **Qué es**: los roles (hasta 2) y los 3 campeones más jugados de cada jugador del snapshot, calculados de sus últimas 10 partidas ranked de Solo/Duo y Flex (Match-V5, `type=ranked`; se descarta toda partida con `queueId` distinto de 420 y 440). Del detalle solo se lee la fila del propio jugador (`teamPosition`, `championId`); el Resumen no guarda ninguna partida ni dato de los otros participantes (las de Solo/Duo alimentan aparte la Muestra Apex, V25). La especificación completa está en el ADR 0006.
- **`apex_resumen`**: una fila por PUUID, con FK a `apex_jugador(puuid)` y `ON DELETE CASCADE` (si el jugador aún no tiene fila, el servicio la crea antes con un upsert). `roles` (`text[]`, hasta 2, solo TOP/JUNGLE/MIDDLE/BOTTOM/UTILITY) y `campeones` (`integer[]`, hasta 3) van del más al menos jugado; `partidas_analizadas` va de 0 a 10. Con menos de 5 partidas válidas el intento igual se guarda (cantidad analizada, listas vacías, fecha) y espera al recálculo. `calculado_en` vence a los 3 días (`genlol.apex.roles-campeones.ttl`); con `calculado_en` nulo la fila solo lleva `fallas` y `proximo_intento_en` (backoff de 10 min × 2^fallas, tope 24 h, tras un 404, una respuesta inservible o un 5xx; columnas propias, distintas de las de `apex_jugador`).
- **Ciclo**: `apex_resumen_estado` (fila única) guarda `tomado_en`, el lease global de 1 minuto tomado con un `UPDATE` atómico (no se suelta: es también el intervalo mínimo entre ciclos del cluster), y `turno` (0 LA2, 1 LA1, 2 NA1, 3 BR1). Cada ciclo procesa 1 jugador (1 pedido de ids y hasta 10 de detalle, más hasta 10 cronologías para la Muestra Apex, siempre a baja prioridad): el de la región del turno o, si no tiene pendientes, de la siguiente; dentro de la región, los que nunca tuvieron resumen antes que los vencidos, de Solo/Duo del mejor al peor y al final los que solo están en Flex. Sin cupo, un 429 o el circuito abierto cortan el ciclo sin falla. Se dispara desde la lectura del Leaderboard y desde las estadísticas de campeón (KAN-111), sin worker ni cron, y se apaga con `genlol.apex.roles-campeones.habilitado`.
- **Lectura**: `paginaLeaderboard` hace un `LEFT JOIN` a `apex_resumen`; `GET /leaderboard` devuelve `roles` (texto) y `campeones` (ids de campeón como texto), vacíos si no hay resumen o es insuficiente. El PUUID no sale en la respuesta ni en los logs.
- **Filtros (KAN-102)**: `GET /leaderboard` acepta `rol` (`TOP`, `JUNGLE`, `MIDDLE`, `BOTTOM` o `UTILITY`, sin distinguir mayúsculas) y `campeon` (id entero de 1 a 10000, solo dígitos), ambos opcionales y combinables. Un valor inválido, repetido o demasiado largo responde 400 `PARAMETRO_INVALIDO` sin repetir el valor. Con filtro, `totalLeaderboard` y `paginaLeaderboard` usan la misma condición sobre un `JOIN` (no `LEFT JOIN`) a `apex_resumen`: `:rol = ANY(r.roles)` y/o `:campeon = ANY(r.campeones)`, unidas con `AND`, siempre con parámetros enlazados. Por eso `total`, `totalPaginas` y el rank siguen la lista filtrada, con el mismo orden que sin filtro. Los jugadores sin Resumen Apex (sin fila, sin calcular o con menos de 5 partidas) quedan fuera con filtro y siguen apareciendo sin él. Sin parámetros la consulta es idéntica a la anterior. `campeon` coincide con cualquiera de los 3 campeones guardados y `rol` con cualquiera de los 2 roles.
- **Índice**: no se agrega ninguno (ni GIN sobre `roles`/`campeones`). El filtro actúa sobre las entradas del snapshot publicado (hasta unos 40 mil jugadores entre regiones y colas), unidas por la clave primaria de `apex_resumen`; el cálculo es de milisegundos y el endpoint tiene tope por IP. Si el volumen crece, la contingencia es una migración nueva con `GIN (roles)` y `GIN (campeones)`.
- **Retención**: sigue la regla del Riot ID y el ícono: sin plazo fijo, se borra a pedido del titular o cuando Riot informa una baja. Borrarlo a mano o purgar requiere el OK explícito del usuario y la copia previa.
- **Rollback**: el script `backend/src/main/resources/db/rollback/revert_V23__apex_resumen.sql` (fuera de `db/migration`) elimina las dos tablas. Borra datos: requiere el OK explícito del usuario y la copia de seguridad previa (`scripts/backup-db.sh`).

## Muestra Apex (V25, KAN-111)

- **Qué es**: las Partidas de Solo/Duo sin Remake que el ciclo del Resumen Apex ya descarga, con sus 10 participantes, para las estadísticas de campeón. Especificación, topes, tamaño y baja en el [ADR 0008](adr/0008-muestra-apex.md).
- **Tablas**: `muestra_partida` y `muestra_participante`. Los arrays de runas, habilidades y compras tienen los mismos nombres, `CHECK` y topes que `participante_build` (V17). Índice `(campeon_id, rol)`.
- **Permisos**: el rol de la app los hereda por los `ALTER DEFAULT PRIVILEGES` de V3.
- **Privacidad**: seudónima. Sin PUUID, Riot ID, nombre, número de participante ni horas; el `riot_id` permite identificar en Riot.
- **Topes**: 20.000 Partidas y 350 MB de base (`genlol.campeones.muestra`). Al llegar se deja de guardar; no se borra nada.
- **Rollback**: `backend/src/main/resources/db/rollback/revert_V25__muestra_apex.sql`. Borra datos: requiere el OK explícito del usuario y la copia de seguridad previa (`scripts/backup-db.sh`).

## Baneos (V26, KAN-114)

- **Qué es**: la columna `baneos integer[]` en `partida` y en `muestra_partida`, con los ids de los campeones baneados, sin repetir, de menor a mayor. Alimenta el ban rate de las estadísticas de campeón.
- **Nulo no es vacío**: nulo = no se sabe (Partidas anteriores a V26, o Riot no mandó los baneos o no cerraban); lista vacía = nadie baneó. Un dato inválido nunca hace perder la Partida.
- **Origen**: `info.teams[].bans[].championId` del detalle que ya se descarga, sin pedidos nuevos. Una sola validación (`ingesta/Baneos`) para la importación y la Muestra Apex; los `CHECK` tienen sus mismos topes. No se guarda quién baneó ni en qué turno.
- **Sin backfill**: solo Partidas nuevas. Volver a importar una guardada no los completa.
- **Rollback**: `backend/src/main/resources/db/rollback/revert_V26__baneos_partida.sql` elimina las dos columnas. Borra datos: requiere el OK explícito del usuario y la copia de seguridad previa (`scripts/backup-db.sh`).

## Estadísticas de campeón (V24, KAN-106)

- **Sin tablas acumuladas**: se calculan al leer desde `participante`, `participante_build` (runas, habilidades y compras, KAN-107 y KAN-108), `partida` y `rango_registro` (ADR 0007), unidas a la Muestra Apex (ADR 0008).
- **Índice**: V24 agrega `participante_campeon_rol_idx` sobre `participante (campeon_id, rol)`. Los índices anteriores empiezan por `perfil_id` o `partida_id` y no sirven para buscar por campeón.
- **Rollback**: el script `backend/src/main/resources/db/rollback/revert_V24__indice_participante_campeon.sql` (fuera de `db/migration`, Flyway no lo aplica solo) elimina solo ese índice. Requiere el OK explícito del usuario y la copia de seguridad previa (`scripts/backup-db.sh`); se copia a una migración nueva `V<n>__revert_indice_participante_campeon.sql` para aplicarlo.
