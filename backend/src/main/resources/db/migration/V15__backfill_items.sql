-- Backfill de ítems, runas y hechizos de las Partidas guardadas antes de KAN-45 (KAN-60). Reemplaza
-- la decisión "sin backfill" de V12. Solo agrega una columna: no borra ni modifica datos.

-- Cuándo el backfill ya revisó la Partida (completada, o sin datos en Riot: 404 o inválida). Nulo =
-- nunca revisada. Hace al backfill reanudable e idempotente: una Partida revisada no se vuelve a
-- pedir a Riot. La ingesta no la toca (sus Partidas ya traen el equipamiento).
ALTER TABLE partida ADD COLUMN items_revisados_en timestamptz;
