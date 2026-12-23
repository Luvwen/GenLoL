-- Reversión de V26__baneos_partida.sql (KAN-114). No está en db/migration: Flyway no lo aplica solo.
-- Borra los baneos guardados: requiere el OK explícito del usuario y una copia de seguridad previa
-- (scripts/backup-db.sh). Para aplicarlo, copiarlo a una migración nueva V<n>__revert_baneos_partida.sql, junto con
-- el despliegue de una versión de la API que no lea ni escriba estas columnas.
ALTER TABLE muestra_partida DROP COLUMN baneos;
ALTER TABLE partida DROP COLUMN baneos;
