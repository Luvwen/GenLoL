-- Reversión de V25__muestra_apex.sql (KAN-111). No está en db/migration: Flyway no lo aplica solo.
-- Borra la Muestra Apex entera: requiere el OK explícito del usuario y una copia de seguridad previa
-- (scripts/backup-db.sh). Para aplicarlo, copiarlo a una migración nueva V<n>__revert_muestra_apex.sql, junto con
-- el despliegue de una versión de la API que no lea estas tablas.
DROP TABLE muestra_participante;
DROP TABLE muestra_partida;
