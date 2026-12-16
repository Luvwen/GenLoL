-- Enriquecimiento de los jugadores Apex (KAN-90): Riot ID e ícono de invocador, completados de a poco
-- por lotes desde la lectura del snapshot (ADR 0005). Viven aparte de apex_entrada porque publicar un
-- snapshot nuevo borra las entradas anteriores y estos datos se reutilizan entre snapshots.
--
-- Rollback: el script db/rollback/revert_V21__apex_jugador.sql (fuera de db/migration: Flyway no lo
-- aplica solo). Borra datos: requiere el OK explícito del usuario y una copia de seguridad previa
-- (scripts/backup-db.sh). Esta migración no se edita.

-- Un jugador Apex por PUUID, sin importar la región ni la cola. Los campos quedan nulos mientras no haya
-- un dato válido; un valor nuevo inválido nunca pisa uno guardado.
CREATE TABLE apex_jugador (
    puuid               varchar(78) PRIMARY KEY,           -- mismo tipo que apex_entrada.puuid
    nombre_juego        varchar(32),
    etiqueta            varchar(8),
    icono_id            integer     CHECK (icono_id BETWEEN 0 AND 100000),
    consultado_en       timestamptz,                       -- última vez que se completó Riot ID e ícono
    fallas              integer     NOT NULL DEFAULT 0 CHECK (fallas >= 0),
    proximo_intento_en  timestamptz                        -- backoff por jugador tras una falla
);

-- Lease del enriquecimiento por región y cola: evita ciclos simultáneos entre instancias y, al no
-- soltarse al terminar, fija el intervalo mínimo entre ciclos.
ALTER TABLE apex_estado ADD COLUMN enriquecimiento_tomado_en timestamptz;
