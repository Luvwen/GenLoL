-- Ícono y nivel del Perfil desde Summoner-v4 (KAN-56): cuándo se consultó por última vez, para
-- pedirlos como máximo una vez cada 10 minutos por Perfil. Nulo = nunca (los Perfiles anteriores).
ALTER TABLE perfil
    ADD COLUMN invocador_consultado_en timestamptz;
