-- Fórmula v1 de la Nota (KAN-16). Pesos por Rol validados por el usuario el 2026-12-05; cada Rol
-- suma 100. "Oro/CS" reparte su peso 50/50 entre oro/min y CS/min (decisión 2026-12-06).
INSERT INTO formula_version (codigo, vigente) VALUES ('v1', true);

INSERT INTO formula_peso (formula_version_id, rol, metrica_codigo, peso)
SELECT v.id, p.rol, p.metrica, p.peso
  FROM formula_version v
 CROSS JOIN (VALUES
    ('TOP',     'KDA', 15), ('TOP',     'PARTICIPACION_KILLS', 10), ('TOP',     'PORCENTAJE_DANO', 20),
    ('TOP',     'ORO_POR_MINUTO', 12.5), ('TOP',     'CS_POR_MINUTO', 12.5),
    ('TOP',     'VISION', 10), ('TOP',     'OBJETIVOS', 20),
    ('JUNGLE',  'KDA', 15), ('JUNGLE',  'PARTICIPACION_KILLS', 20), ('JUNGLE',  'PORCENTAJE_DANO', 10),
    ('JUNGLE',  'ORO_POR_MINUTO', 7.5), ('JUNGLE',  'CS_POR_MINUTO', 7.5),
    ('JUNGLE',  'VISION', 10), ('JUNGLE',  'OBJETIVOS', 30),
    ('MIDDLE',  'KDA', 15), ('MIDDLE',  'PARTICIPACION_KILLS', 15), ('MIDDLE',  'PORCENTAJE_DANO', 25),
    ('MIDDLE',  'ORO_POR_MINUTO', 12.5), ('MIDDLE',  'CS_POR_MINUTO', 12.5),
    ('MIDDLE',  'VISION', 5), ('MIDDLE',  'OBJETIVOS', 15),
    ('BOTTOM',  'KDA', 15), ('BOTTOM',  'PARTICIPACION_KILLS', 10), ('BOTTOM',  'PORCENTAJE_DANO', 30),
    ('BOTTOM',  'ORO_POR_MINUTO', 15), ('BOTTOM',  'CS_POR_MINUTO', 15),
    ('BOTTOM',  'VISION', 5), ('BOTTOM',  'OBJETIVOS', 10),
    ('UTILITY', 'KDA', 15), ('UTILITY', 'PARTICIPACION_KILLS', 25), ('UTILITY', 'PORCENTAJE_DANO', 5),
    ('UTILITY', 'ORO_POR_MINUTO', 2.5), ('UTILITY', 'CS_POR_MINUTO', 2.5),
    ('UTILITY', 'VISION', 35), ('UTILITY', 'OBJETIVOS', 15)
 ) AS p (rol, metrica, peso)
 WHERE v.codigo = 'v1';
