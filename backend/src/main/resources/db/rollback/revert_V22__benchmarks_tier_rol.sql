-- Reversión de V22__benchmarks_tier_rol.sql (KAN-81). No está en db/migration: Flyway no lo aplica solo.
-- Borra los benchmarks acumulados y el marcador de Partidas acumuladas: requiere el OK explícito del
-- usuario y una copia de seguridad previa (scripts/backup-db.sh). Para aplicarlo, copiarlo a una
-- migración nueva V<n>__revert_benchmarks_tier_rol.sql. Los benchmarks se pueden reconstruir con el
-- backfill (--comando=benchmark) tras volver a aplicar V22.
DROP TABLE benchmark_partida;
DROP TABLE benchmark_rol;
DROP TABLE benchmark_tier_rol;
