-- Pestaña Equipos estilo op.gg (KAN-79). Solo hacia adelante y solo para Partidas nuevas: las ya
-- guardadas quedan con nulos (un backfill futuro puede completarlas desde Match-V5, como
-- docs/backfill-build.md). Todo nulable: nulo = Partida vieja o dato que Riot no mandó o no cerraba.
ALTER TABLE participante
    ADD COLUMN dano_recibido         integer  CHECK (dano_recibido >= 0),
    ADD COLUMN centinelas_colocadas  smallint CHECK (centinelas_colocadas >= 0),
    ADD COLUMN centinelas_destruidas smallint CHECK (centinelas_destruidas >= 0),
    ADD COLUMN centinelas_control    smallint CHECK (centinelas_control >= 0),
    ADD COLUMN nivel_invocador       smallint CHECK (nivel_invocador BETWEEN 1 AND 10000);

-- Rollback: una migración nueva V<n>__revert_participante_equipos.sql con
--   ALTER TABLE participante DROP COLUMN dano_recibido, DROP COLUMN centinelas_colocadas,
--       DROP COLUMN centinelas_destruidas, DROP COLUMN centinelas_control, DROP COLUMN nivel_invocador;
-- Borra datos: requiere el OK explícito del usuario y una copia de seguridad previa. Esta no se edita.
