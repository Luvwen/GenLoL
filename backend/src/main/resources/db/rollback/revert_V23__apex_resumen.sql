-- Reversión de V23__apex_resumen.sql (KAN-101). No está en db/migration: Flyway no lo aplica solo.
-- Borra los resúmenes (roles y campeones) de jugadores Apex guardados: requiere el OK explícito del usuario
-- y una copia de seguridad previa (scripts/backup-db.sh). Para aplicarlo, copiarlo a una migración nueva
-- V<n>__revert_apex_resumen.sql.
DROP TABLE apex_resumen_estado;
DROP TABLE apex_resumen;
