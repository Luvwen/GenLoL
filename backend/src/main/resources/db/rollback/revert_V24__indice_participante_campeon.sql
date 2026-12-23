-- Reversión de V24__indice_participante_campeon.sql (KAN-106). No está en db/migration: Flyway no lo aplica
-- solo. Elimina un índice (no borra datos): requiere el OK explícito del usuario y una copia de seguridad
-- previa (scripts/backup-db.sh). Para aplicarlo, copiarlo a una migración nueva
-- V<n>__revert_indice_participante_campeon.sql.
DROP INDEX participante_campeon_rol_idx;
