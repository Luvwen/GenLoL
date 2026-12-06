-- Cooldown de la Actualización a demanda (KAN-14): desde cuándo se puede volver a actualizar un
-- Perfil. Se reserva de forma atómica con un UPDATE condicional y usa la hora de la base, así
-- sobrevive a reinicios de la API y no depende del reloj de cada instancia.
ALTER TABLE perfil ADD COLUMN actualizable_desde timestamptz;

-- Perfiles ya importados: el cooldown corre desde su última Actualización.
UPDATE perfil
   SET actualizable_desde = ultima_actualizacion + interval '5 minutes'
 WHERE ultima_actualizacion IS NOT NULL;
