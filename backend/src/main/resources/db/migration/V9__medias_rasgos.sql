-- Medias de los rasgos de estilo por personaje y Rol (KAN-29, épica KAN-27). Se actualizan al
-- guardar cada Partida, en la misma transacción (sin jobs, ADR 0004), con un upsert atómico de suma
-- y cantidad. La clasificación en Fortalezas y Puntos débiles se calcula al leer, no se guarda.
-- Solo cuentan colas evaluables, sin Remake ni Abandono, con Rol y con valor.

CREATE TABLE rasgo (
    codigo  varchar(32) PRIMARY KEY,
    nombre  varchar(64) NOT NULL
);

INSERT INTO rasgo (codigo, nombre) VALUES
    ('CS_10',               'Buen farmeador (CS a los 10 min)'),
    ('PRESION_TEMPRANA',    'Presión temprana'),
    ('VISION_COLOCADA',     'Coloca visión'),
    ('VISION_NEGADA',       'Deniega visión'),
    ('PARTICIPACION_KILLS', 'Alta participación en kills'),
    ('KILLS_BAJO_TORRE',    'Divea bien'),
    ('MUERTES',             'Muere poco');

CREATE TABLE rasgo_media (
    campeon_id    integer          NOT NULL,
    rol_codigo    varchar(8)       NOT NULL REFERENCES rol (codigo),
    rasgo_codigo  varchar(32)      NOT NULL REFERENCES rasgo (codigo),
    suma          double precision NOT NULL CHECK (suma >= 0 AND suma < 'Infinity'),
    cantidad      bigint           NOT NULL CHECK (cantidad > 0),
    PRIMARY KEY (campeon_id, rol_codigo, rasgo_codigo)
);

COMMENT ON TABLE rasgo_media IS 'Suma y cantidad de cada rasgo por personaje y Rol; media = suma / cantidad';

-- Participantes guardados desde V8 (antes de esta migración): se suman una vez.
INSERT INTO rasgo_media (campeon_id, rol_codigo, rasgo_codigo, suma, cantidad)
SELECT x.campeon_id, x.rol, v.rasgo, sum(v.valor), count(*)
  FROM participante x
  JOIN partida p ON p.id = x.partida_id
  JOIN cola c ON c.id = p.cola_id
 CROSS JOIN LATERAL (VALUES
        ('CS_10', x.rasgo_cs_10),
        ('PRESION_TEMPRANA', x.rasgo_presion_temprana),
        ('VISION_COLOCADA', x.rasgo_vision_colocada),
        ('VISION_NEGADA', x.rasgo_vision_negada),
        ('PARTICIPACION_KILLS', x.rasgo_participacion_kills),
        ('KILLS_BAJO_TORRE', x.rasgo_kills_bajo_torre),
        ('MUERTES', x.rasgo_muertes)) AS v (rasgo, valor)
 WHERE c.evaluable AND NOT p.es_remake AND NOT x.abandono AND x.rol IS NOT NULL AND v.valor IS NOT NULL
 GROUP BY x.campeon_id, x.rol, v.rasgo;
