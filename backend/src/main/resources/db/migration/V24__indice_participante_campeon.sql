-- Estadísticas de campeón (KAN-106, ADR 0007): se calculan al leer, buscando los Participantes por campeón
-- (y agrupando por Rol). Sin este índice cada consulta recorrería toda la tabla participante; los índices
-- que ya existen empiezan por perfil_id o partida_id y no sirven para esto.
--
-- Rollback: el script db/rollback/revert_V24__indice_participante_campeon.sql (fuera de db/migration: Flyway
-- no lo aplica solo). Elimina el índice: requiere el OK explícito del usuario y una copia de seguridad previa
-- (scripts/backup-db.sh). Esta migración no se edita.
CREATE INDEX participante_campeon_rol_idx ON participante (campeon_id, rol);
