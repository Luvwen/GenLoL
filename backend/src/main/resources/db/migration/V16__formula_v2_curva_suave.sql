-- Fórmula v2 de la Nota (KAN-67): mismos pesos que v1, con una curva suave sobre la Nota. El Puesto
-- no cambia. Al arrancar, la API recalcula todas las Partidas y recién ahí la lectura pasa a v2
-- (KAN-19, ADR 0002); las Evaluaciones de v1 se conservan.
--
-- Para volver atrás, una migración nueva que marque v1 vigente y v2 no vigente: al arrancar se
-- completan las Partidas que le falten a v1 y vuelve a ser la de lectura.
ALTER TABLE formula_version ADD COLUMN curva varchar(16) NOT NULL DEFAULT 'LINEAL'
    CONSTRAINT formula_version_curva_check CHECK (curva IN ('LINEAL', 'SUAVE'));

-- Primero se baja v1: a lo sumo hay una vigente (formula_version_vigente_idx).
UPDATE formula_version SET vigente = false WHERE vigente;
INSERT INTO formula_version (codigo, vigente, curva) VALUES ('v2', true, 'SUAVE');

INSERT INTO formula_peso (formula_version_id, rol, metrica_codigo, peso)
SELECT v2.id, p.rol, p.metrica_codigo, p.peso
  FROM formula_peso p
  JOIN formula_version v1 ON v1.id = p.formula_version_id AND v1.codigo = 'v1'
 CROSS JOIN formula_version v2
 WHERE v2.codigo = 'v2';
