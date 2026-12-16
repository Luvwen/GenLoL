-- Reversión de V21__apex_jugador.sql (KAN-90). No está en db/migration: Flyway no lo aplica solo.
-- Borra los Riot ID e íconos de jugadores Apex guardados: requiere el OK explícito del usuario y una
-- copia de seguridad previa (scripts/backup-db.sh). Para aplicarlo, copiarlo a una migración nueva
-- V<n>__revert_apex_jugador.sql.
ALTER TABLE apex_estado DROP COLUMN enriquecimiento_tomado_en;
DROP TABLE apex_jugador;
