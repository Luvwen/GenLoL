-- Benchmarks de las 7 Métricas de la Nota por tier y Rol (KAN-81): el promedio de cada Métrica entre
-- los Participantes evaluables, acumulado al guardar cada Partida (suma y cantidad, como rasgo_media)
-- para que la lectura nunca agregue sobre toda la base.
--
-- Rollback: el script db/rollback/revert_V22__benchmarks_tier_rol.sql (fuera de db/migration: Flyway no
-- lo aplica solo). Borra datos: requiere el OK explícito del usuario y una copia de seguridad previa
-- (scripts/backup-db.sh). Esta migración no se edita.

-- Suma y cantidad por tier, Rol y Métrica. Solo cuentan Participantes con tier conocido.
CREATE TABLE benchmark_tier_rol (
    tier_codigo     varchar(16)      NOT NULL REFERENCES tier (codigo),
    rol_codigo      varchar(8)       NOT NULL REFERENCES rol (codigo),
    metrica_codigo  varchar(32)      NOT NULL REFERENCES metrica (codigo),
    suma            double precision NOT NULL,
    cantidad        bigint           NOT NULL CHECK (cantidad > 0),
    PRIMARY KEY (tier_codigo, rol_codigo, metrica_codigo)
);

-- Promedio global del Rol (todos los Participantes elegibles, tengan o no tier): es el respaldo cuando
-- el tier no tiene muestras suficientes.
CREATE TABLE benchmark_rol (
    rol_codigo      varchar(8)       NOT NULL REFERENCES rol (codigo),
    metrica_codigo  varchar(32)      NOT NULL REFERENCES metrica (codigo),
    suma            double precision NOT NULL,
    cantidad        bigint           NOT NULL CHECK (cantidad > 0),
    PRIMARY KEY (rol_codigo, metrica_codigo)
);

-- Marcador de idempotencia: una Partida con fila aquí ya fue acumulada (o se descartó por no ser
-- elegible) y no vuelve a sumarse, sea por reimportación o por el backfill.
CREATE TABLE benchmark_partida (
    partida_id    bigint      PRIMARY KEY REFERENCES partida (id) ON DELETE CASCADE,
    acumulada_en  timestamptz NOT NULL DEFAULT now()
);
