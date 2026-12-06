-- Datos de catálogo (KAN-11). Las colas desconocidas las agrega la importación como no evaluables.

INSERT INTO region (codigo, ruteo, nombre) VALUES
    ('br1',  'americas', 'Brasil'),
    ('la1',  'americas', 'Latinoamérica Norte'),
    ('la2',  'americas', 'Latinoamérica Sur'),
    ('na1',  'americas', 'Norteamérica'),
    ('jp1',  'asia',     'Japón'),
    ('kr',   'asia',     'Corea'),
    ('eun1', 'europe',   'Europa Nórdica y Este'),
    ('euw1', 'europe',   'Europa Oeste'),
    ('me1',  'europe',   'Medio Oriente'),
    ('ru',   'europe',   'Rusia'),
    ('tr1',  'europe',   'Turquía'),
    ('oc1',  'sea',      'Oceanía'),
    ('sg2',  'sea',      'Sudeste Asiático'),
    ('tw2',  'sea',      'Taiwán'),
    ('vn2',  'sea',      'Vietnam');

INSERT INTO cola (id, nombre, evaluable, jugadores) VALUES
    (400,  'Normal Draft',      true,  10),
    (420,  'Ranked Solo/Duo',   true,  10),
    (440,  'Ranked Flex',       true,  10),
    (450,  'ARAM',              false, 10),
    (490,  'Quickplay',         false, 10),
    (1700, 'Arena',             false, 16);

INSERT INTO rol (codigo, nombre) VALUES
    ('TOP',     'Top'),
    ('JUNGLE',  'Jungla'),
    ('MIDDLE',  'Mid'),
    ('BOTTOM',  'ADC'),
    ('UTILITY', 'Support');

INSERT INTO metrica (codigo, nombre) VALUES
    ('KDA',                 'KDA'),
    ('PARTICIPACION_KILLS', 'Participación en kills'),
    ('PORCENTAJE_DANO',     '% de daño'),
    ('ORO_POR_MINUTO',      'Oro por minuto'),
    ('CS_POR_MINUTO',       'CS por minuto'),
    ('VISION',              'Visión'),
    ('OBJETIVOS',           'Objetivos');
