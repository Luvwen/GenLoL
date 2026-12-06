-- Rasgos por personaje (KAN-32): las Partidas de un Perfil con un personaje se buscan por
-- (perfil_id, campeon_id), así la consulta lee solo esas filas y no todo el historial del Perfil.
-- Se suma al índice por perfil_id, que sigue usando el historial.
CREATE INDEX participante_perfil_campeon_idx ON participante (perfil_id, campeon_id);
