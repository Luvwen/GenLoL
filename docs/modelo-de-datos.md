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
| `cola` | Colas de Riot; `evaluable` dice si llevan Nota, `jugadores` la cantidad fija | `id` (queueId) |
| `metrica` | Métricas que usa la Fórmula y el Desglose | `codigo` |
| `perfil` | Un Perfil (cuenta de Riot) y su última Actualización | `puuid` |
| `partida` | Una Partida: cola, inicio, duración, versión, Remake | `riot_id` |
| `participante` | Lo que hizo un Perfil en una Partida: Rol, campeón, stats, Abandono | `(partida_id, perfil_id)` |
| `formula_version` | Versiones de la Fórmula; a lo sumo una vigente | `codigo` |
| `formula_peso` | Peso de cada Métrica por Rol en una versión | `(versión, rol, métrica)` |
| `evaluacion` | Nota y Puesto de un Participante con una versión | `(participante, versión)` |
| `desglose` | Valor del jugador vs. referencia, por Métrica, con Fortaleza / Punto débil | `(participante, versión, métrica)` |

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
- **Una Evaluación por versión de la Fórmula** ([ADR 0002](adr/0002-recalcular-notas-al-cambiar-formula.md)).
  Recalcular inserta las Evaluaciones de la versión nueva; las anteriores se conservan hasta que se
  decida limpiarlas (borrado = consultar al usuario).
- **Integridad en la base, no solo en el código.**
  - `CHECK` en rangos (Nota 0–10, Puesto 1–10, stats ≥ 0, Rol válido).
  - Un Abandono puede tener `segundo_salida`; quien no abandonó, no.
  - Una Partida de una cola con cantidad fija (5v5 = 10) debe tener exactamente esa cantidad de
    Participantes: lo verifica un trigger diferido al confirmar la transacción.
  - Índice parcial único: a lo sumo una versión de la Fórmula vigente.
- **Borrado.** Borrar una Partida arrastra sus Participantes, Evaluaciones y Desgloses (`ON DELETE
  CASCADE`): es la unidad de la retención. Un Perfil con Participaciones no se puede borrar: primero
  se purgan sus Partidas (que también son de otros nueve jugadores). Índices por fecha para purgar:
  `partida.inicio` y `perfil.ultima_actualizacion`.
- **Roles.** Flyway puede migrar con un rol dueño del esquema (`DB_MIGRATIONS_USERNAME` /
  `DB_MIGRATIONS_PASSWORD`) y la app conectarse con uno sin permisos de DDL (`DB_USERNAME`). Si no
  se definen, ambos usan el de la app.
  Cualquier borrado lo confirma el usuario antes (ver `claude.md`).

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

`scripts/backup-db.sh` hace un `pg_dump` (formato custom) de la base del `.env` usando Docker y lo
guarda en `~/GenLoL-backups` (fuera del repo, que es público). Se corre en cada chat nuevo antes de
la primera interacción con la base. Restaurar: `pg_restore --clean --no-owner -d <url> <archivo>`
(reemplaza datos: requiere OK del usuario).
