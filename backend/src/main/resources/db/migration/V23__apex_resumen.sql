-- Resumen Apex (KAN-101, ADR 0006): roles y campeones más jugados de cada jugador Apex, calculados de sus
-- últimas 10 partidas ranked (Match-V5) de a un jugador por ciclo, desde la lectura del Leaderboard. Solo se
-- guarda el agregado: ni ids de partida ni datos de los otros participantes.
--
-- Rollback: el script db/rollback/revert_V23__apex_resumen.sql (fuera de db/migration: Flyway no lo
-- aplica solo). Borra datos: requiere el OK explícito del usuario y una copia de seguridad previa
-- (scripts/backup-db.sh). Esta migración no se edita.

-- Un resumen por PUUID. Sin calcular (calculado_en nulo) la fila solo lleva el backoff de las fallas.
-- Un cálculo con menos de 5 partidas válidas se guarda igual: cantidad analizada y listas vacías.
CREATE TABLE apex_resumen (
    puuid               varchar(78) PRIMARY KEY REFERENCES apex_jugador (puuid) ON DELETE CASCADE,
    roles               text[]      NOT NULL DEFAULT '{}',      -- hasta 2 teamPosition, del más al menos jugado
    campeones           integer[]   NOT NULL DEFAULT '{}',      -- hasta 3 championId, del más al menos jugado
    partidas_analizadas smallint    NOT NULL DEFAULT 0 CHECK (partidas_analizadas BETWEEN 0 AND 10),
    calculado_en        timestamptz,                            -- vence a los 3 días (ttl)
    fallas              integer     NOT NULL DEFAULT 0 CHECK (fallas >= 0),
    proximo_intento_en  timestamptz,                            -- backoff propio, distinto al de apex_jugador
    CHECK (cardinality(roles) <= 2
        AND roles <@ ARRAY['TOP', 'JUNGLE', 'MIDDLE', 'BOTTOM', 'UTILITY']::text[]),
    CHECK (cardinality(campeones) <= 3),
    CHECK (calculado_en IS NOT NULL OR (partidas_analizadas = 0 AND cardinality(roles) = 0
        AND cardinality(campeones) = 0))
);

-- Estado del ciclo global (un solo cluster de Match-V5 para las cuatro regiones): una única fila. El lease
-- no se suelta al terminar, así que también es el intervalo mínimo entre ciclos (1 minuto). turno es la
-- región que empieza el próximo ciclo (0 LA2, 1 LA1, 2 NA1, 3 BR1).
CREATE TABLE apex_resumen_estado (
    id         smallint    PRIMARY KEY CHECK (id = 1),
    tomado_en  timestamptz,
    turno      smallint    NOT NULL DEFAULT 0 CHECK (turno BETWEEN 0 AND 3)
);

INSERT INTO apex_resumen_estado (id) VALUES (1);
