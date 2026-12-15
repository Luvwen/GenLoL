-- KAN-76: un jugador promedio tiene que sacar 5. La curva SUAVE de v2 (KAN-67) lo subía a 6,38, así
-- que vuelve a ser vigente v1 (misma curva LINEAL: promedio = 5,00). v2 no se borra: queda con sus
-- Evaluaciones y su curva SUAVE, y se puede volver a ella.
--
-- Al arrancar, RecalculoService completa las Partidas que le falten a v1 (las evaluadas solo con v2)
-- y recién entonces v1 pasa a ser la versión de lectura (KAN-19, ADR 0002). v1 conserva su
-- recalculada_en (V7), pero v2 la tiene más reciente: la lectura sigue en v2 hasta que termina.
--
-- Rollback: una migración nueva V<n>__revert_nota_promedio_cinco.sql que haga lo inverso
-- (UPDATE formula_version SET vigente = false WHERE codigo = 'v1'; y después vigente = true
-- WHERE codigo = 'v2'). Esta no se edita.

-- Primero se baja v2: a lo sumo hay una vigente (formula_version_vigente_idx).
UPDATE formula_version SET vigente = false WHERE codigo = 'v2';
UPDATE formula_version SET vigente = true WHERE codigo = 'v1';
