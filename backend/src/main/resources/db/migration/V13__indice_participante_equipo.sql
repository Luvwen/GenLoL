-- Duos probables del historial (KAN-46): se buscan compañeros del mismo equipo de una Partida.
CREATE INDEX participante_partida_equipo_idx ON participante (partida_id, equipo);
