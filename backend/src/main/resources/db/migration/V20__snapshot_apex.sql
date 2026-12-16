-- Snapshot Apex (KAN-89): Challenger, Grandmaster y Master de Solo/Duo y Flex por región, refrescado
-- a demanda con TTL de 1 h (ADR 0005). Solo se conserva el snapshot publicado de cada región y cola:
-- al publicar uno nuevo, la app borra los anteriores (purga autorizada por el usuario en KAN-89).
--
-- Rollback: el script db/rollback/revert_V20__snapshot_apex.sql (fuera de db/migration: Flyway no lo
-- aplica solo). Se corre a mano o se copia a una migración V<n>__revert_snapshot_apex.sql. Borra
-- datos: requiere el OK explícito del usuario y una copia de seguridad previa (scripts/backup-db.sh).
-- Esta migración no se edita.

-- Un snapshot: la foto de una región y cola en un momento.
CREATE TABLE apex_snapshot (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    region_codigo   varchar(8)  NOT NULL REFERENCES region (codigo),
    cola_id         integer     NOT NULL REFERENCES cola (id),
    creado_en       timestamptz NOT NULL,
    total_entradas  integer     NOT NULL CHECK (total_entradas >= 0)
);

CREATE INDEX apex_snapshot_region_cola_idx ON apex_snapshot (region_codigo, cola_id);

-- Una entrada por jugador del snapshot (hasta ~13.000 por región y cola). Borrar el snapshot borra sus entradas.
CREATE TABLE apex_entrada (
    snapshot_id   bigint      NOT NULL REFERENCES apex_snapshot (id) ON DELETE CASCADE,
    puuid         varchar(78) NOT NULL,
    tier_codigo   varchar(16) NOT NULL REFERENCES tier (codigo),
    liga_puntos   integer     NOT NULL CHECK (liga_puntos >= 0),
    division      varchar(3)  CHECK (division IN ('I', 'II', 'III', 'IV')),
    victorias     integer     NOT NULL CHECK (victorias >= 0),
    derrotas      integer     NOT NULL CHECK (derrotas >= 0),
    veterano      boolean     NOT NULL,
    inactivo      boolean     NOT NULL,
    nuevo         boolean     NOT NULL,
    racha         boolean     NOT NULL,
    PRIMARY KEY (snapshot_id, puuid)
);

-- Estado del refresco por región y cola: cuál snapshot está publicado, cuándo, y el control de
-- concurrencia (refresco_tomado_en) y de reintentos (fallas y próximo intento).
CREATE TABLE apex_estado (
    region_codigo         varchar(8)  NOT NULL REFERENCES region (codigo),
    cola_id               integer     NOT NULL REFERENCES cola (id),
    snapshot_publicado_id bigint      REFERENCES apex_snapshot (id),
    actualizado_en        timestamptz,
    refresco_tomado_en    timestamptz,
    fallas_consecutivas   integer     NOT NULL DEFAULT 0 CHECK (fallas_consecutivas >= 0),
    proximo_intento_en    timestamptz,
    PRIMARY KEY (region_codigo, cola_id)
);

-- LAS, LAN, NA y BR en Solo/Duo (420) y Flex (440).
INSERT INTO apex_estado (region_codigo, cola_id)
SELECT r.codigo, c.id
FROM region r
CROSS JOIN cola c
WHERE r.codigo IN ('la2', 'la1', 'na1', 'br1')
  AND c.id IN (420, 440);
