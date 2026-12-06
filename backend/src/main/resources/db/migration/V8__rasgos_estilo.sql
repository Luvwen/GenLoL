-- Valores de los rasgos de estilo de juego v1 por Participante (KAN-28, épica KAN-27). Solo
-- descriptivos: no entran en la Nota. Nullable: las Partidas ya guardadas quedan sin valor (no se
-- reimportan) y un dato que falta o es inválido en Riot también queda nulo. Los CHECK impiden
-- negativos, NaN e Infinity (en Postgres NaN es mayor que cualquier número, así que el tope lo
-- excluye) y valores absurdos.
ALTER TABLE participante
    ADD COLUMN rasgo_cs_10               double precision
        CHECK (rasgo_cs_10 >= 0 AND rasgo_cs_10 <= 400),
    ADD COLUMN rasgo_presion_temprana    double precision
        CHECK (rasgo_presion_temprana >= 0 AND rasgo_presion_temprana <= 60),
    ADD COLUMN rasgo_vision_colocada     double precision
        CHECK (rasgo_vision_colocada >= 0 AND rasgo_vision_colocada <= 20),
    ADD COLUMN rasgo_vision_negada       double precision
        CHECK (rasgo_vision_negada >= 0 AND rasgo_vision_negada <= 20),
    ADD COLUMN rasgo_participacion_kills double precision
        CHECK (rasgo_participacion_kills >= 0 AND rasgo_participacion_kills <= 1),
    ADD COLUMN rasgo_kills_bajo_torre    double precision
        CHECK (rasgo_kills_bajo_torre >= 0 AND rasgo_kills_bajo_torre <= 10),
    ADD COLUMN rasgo_muertes             double precision
        CHECK (rasgo_muertes >= 0 AND rasgo_muertes <= 10);

COMMENT ON COLUMN participante.rasgo_cs_10 IS 'CS a los 10 min (súbditos de línea + jungla)';
COMMENT ON COLUMN participante.rasgo_presion_temprana IS 'Kills + asistencias en los primeros minutos';
COMMENT ON COLUMN participante.rasgo_vision_colocada IS 'Wards + control wards colocados por minuto';
COMMENT ON COLUMN participante.rasgo_vision_negada IS 'Wards destruidos por minuto';
COMMENT ON COLUMN participante.rasgo_participacion_kills IS 'Fracción de las kills del equipo en las que participó (0 a 1)';
COMMENT ON COLUMN participante.rasgo_kills_bajo_torre IS 'Kills cerca de torre enemiga por minuto';
COMMENT ON COLUMN participante.rasgo_muertes IS 'Muertes por minuto (menos es mejor)';
