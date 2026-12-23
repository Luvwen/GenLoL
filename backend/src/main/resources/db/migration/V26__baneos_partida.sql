-- Baneos por Partida (KAN-114, ADR 0008): los campeones baneados, para el ban rate de las estadísticas de campeón.
-- Solo agrega una columna nula a partida y a muestra_partida: no toca ninguna fila.
--   nulo        = no se sabe: Partidas anteriores a esta migración, o Riot no mandó los baneos o no cerraban;
--   lista vacía = nadie baneó.
-- Ids sin repetir; no se guarda quién baneó ni en qué turno. No hay backfill.
-- El tope del CHECK es el de la validación (ingesta/Baneos): 16 equipos con 10 baneos.
--
-- Rollback: el script db/rollback/revert_V26__baneos_partida.sql (fuera de db/migration: Flyway no lo aplica solo).
-- Borra datos: requiere el OK explícito del usuario y una copia de seguridad previa (scripts/backup-db.sh).
-- Esta migración no se edita.

ALTER TABLE partida ADD COLUMN baneos integer[]
    CONSTRAINT partida_baneos_check CHECK (cardinality(baneos) <= 160
        AND array_position(baneos, NULL) IS NULL
        AND 1 <= ALL (baneos) AND 999999 >= ALL (baneos));

ALTER TABLE muestra_partida ADD COLUMN baneos integer[]
    CONSTRAINT muestra_partida_baneos_check CHECK (cardinality(baneos) <= 160
        AND array_position(baneos, NULL) IS NULL
        AND 1 <= ALL (baneos) AND 999999 >= ALL (baneos));
