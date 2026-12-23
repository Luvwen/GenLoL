-- Muestra Apex (KAN-111, ADR 0008): Partidas de Ranked Solo/Duo que el ciclo del Resumen Apex ya descarga, con sus
-- 10 participantes, para sumarlas a las estadísticas de campeón. Solo agrega tablas. Es seudónima: no guarda PUUID,
-- Riot ID, nombre ni el número de participante de Riot, pero sí el id de la Partida, con el que se podría averiguar
-- en Riot quién la jugó. No guarda la hora de inicio ni la de captura.
--
-- Rollback: el script db/rollback/revert_V25__muestra_apex.sql (fuera de db/migration: Flyway no lo aplica solo).
-- Borra datos: requiere el OK explícito del usuario y una copia de seguridad previa (scripts/backup-db.sh).
-- Esta migración no se edita.
--
-- Los permisos del rol de la app los heredan las tablas nuevas (ALTER DEFAULT PRIVILEGES de V3).

CREATE TABLE muestra_partida (
    id             bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    riot_id        varchar(32) NOT NULL UNIQUE,                 -- matchId de Riot, como partida.riot_id
    region_codigo  varchar(8)  NOT NULL REFERENCES region (codigo),
    dia            date        NOT NULL,                        -- día (UTC) del inicio
    parche         varchar(8)                                   -- p. ej. '16.24'; nulo si Riot no lo mandó bien
);

-- Los arrays, CHECK y topes son los de participante_build (V17); hechizos y estilo secundario, los de V12.
CREATE TABLE muestra_participante (
    muestra_partida_id bigint     NOT NULL REFERENCES muestra_partida (id) ON DELETE CASCADE,
    campeon_id         integer    NOT NULL CHECK (campeon_id > 0),
    rol                varchar(8) REFERENCES rol (codigo),
    gano               boolean    NOT NULL,
    tier_codigo        varchar(16) REFERENCES tier (codigo),    -- del snapshot Solo/Duo; nulo si no está
    hechizo1           integer    CHECK (hechizo1 BETWEEN 1 AND 99999),
    hechizo2           integer    CHECK (hechizo2 BETWEEN 1 AND 99999),
    estilo_principal   integer    CHECK (estilo_principal BETWEEN 1 AND 99999),
    estilo_secundario  integer    CHECK (estilo_secundario BETWEEN 1 AND 99999),
    runas_principales  integer[]  CHECK (cardinality(runas_principales) BETWEEN 1 AND 6
                           AND array_position(runas_principales, NULL) IS NULL
                           AND 1 <= ALL (runas_principales) AND 99999 >= ALL (runas_principales)),
    runas_secundarias  integer[]  CHECK (cardinality(runas_secundarias) BETWEEN 1 AND 6
                           AND array_position(runas_secundarias, NULL) IS NULL
                           AND 1 <= ALL (runas_secundarias) AND 99999 >= ALL (runas_secundarias)),
    fragmentos         integer[]  CHECK (cardinality(fragmentos) = 3
                           AND array_position(fragmentos, NULL) IS NULL
                           AND 1 <= ALL (fragmentos) AND 99999 >= ALL (fragmentos)),
    habilidades        smallint[] CHECK (cardinality(habilidades) <= 30
                           AND array_position(habilidades, NULL) IS NULL
                           AND 1 <= ALL (habilidades) AND 4 >= ALL (habilidades)),
    evento_segundos    integer[]  CHECK (cardinality(evento_segundos) <= 300
                           AND array_position(evento_segundos, NULL) IS NULL
                           AND 0 <= ALL (evento_segundos)),
    evento_items       integer[]  CHECK (array_position(evento_items, NULL) IS NULL
                           AND 1 <= ALL (evento_items) AND 999999 >= ALL (evento_items)),
    evento_ventas      boolean[]  CHECK (array_position(evento_ventas, NULL) IS NULL),
    CONSTRAINT muestra_participante_eventos_parejos CHECK (
        num_nulls(evento_segundos, evento_items, evento_ventas) IN (0, 3)
        AND cardinality(evento_segundos) IS NOT DISTINCT FROM cardinality(evento_items)
        AND cardinality(evento_segundos) IS NOT DISTINCT FROM cardinality(evento_ventas)),
    -- En Solo/Duo un campeón no se repite en la Partida; la clave también sirve al borrado en cascada.
    PRIMARY KEY (muestra_partida_id, campeon_id)
);

CREATE INDEX muestra_participante_campeon_rol_idx ON muestra_participante (campeon_id, rol);
