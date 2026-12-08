-- Recálculo de Notas al cambiar la Fórmula (KAN-19, ADR 0002). Una versión queda "recalculada"
-- cuando todas las Partidas evaluables tienen su Evaluación con ella. La lectura usa la versión
-- recalculada más reciente, así nunca mezcla Notas de dos versiones mientras dura un recálculo.
ALTER TABLE formula_version ADD COLUMN recalculada_en timestamptz;

-- La versión vigente ya evaluó todas las Partidas guardadas al importarlas.
UPDATE formula_version SET recalculada_en = now() WHERE vigente;
