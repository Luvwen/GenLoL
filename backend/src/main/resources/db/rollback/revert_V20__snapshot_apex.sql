-- Reversión de V20__snapshot_apex.sql (KAN-89). No está en db/migration: Flyway no lo aplica solo.
-- Borra los snapshots Apex guardados: requiere el OK explícito del usuario y una copia de seguridad
-- previa (scripts/backup-db.sh). Para aplicarlo, copiarlo a una migración nueva V<n>__revert_snapshot_apex.sql.
DROP TABLE apex_estado;
DROP TABLE apex_entrada;
DROP TABLE apex_snapshot;
