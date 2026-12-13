-- Build de cada Participante (KAN-69): runas completas, orden de compra y subidas de habilidades.
-- Solo hacia adelante: no borra ni modifica datos. Las Partidas ya guardadas quedan sin fila hasta que
-- corra su backfill (docs/backfill-build.md).

-- Excepción deliberada a la 1FN: una fila por Participante con arrays, en lugar de una fila por evento
-- (unas 600 por Partida). La base es gratuita (ADR 0004), los arrays se leen y escriben siempre enteros
-- y ningún evento se consulta suelto. Cada array nulo = sin dato; vacío = Riot lo mandó sin eventos.
CREATE TABLE participante_build (
    participante_id    bigint PRIMARY KEY REFERENCES participante (id) ON DELETE CASCADE,
    estilo_principal   integer CHECK (estilo_principal BETWEEN 1 AND 99999),
    -- En el orden de Riot; la primera de las principales es la runa clave.
    runas_principales  integer[] CHECK (cardinality(runas_principales) BETWEEN 1 AND 6
                           AND array_position(runas_principales, NULL) IS NULL
                           AND 1 <= ALL (runas_principales) AND 99999 >= ALL (runas_principales)),
    runas_secundarias  integer[] CHECK (cardinality(runas_secundarias) BETWEEN 1 AND 6
                           AND array_position(runas_secundarias, NULL) IS NULL
                           AND 1 <= ALL (runas_secundarias) AND 99999 >= ALL (runas_secundarias)),
    -- Ofensivo, flexible y defensivo.
    fragmentos         integer[] CHECK (cardinality(fragmentos) = 3
                           AND array_position(fragmentos, NULL) IS NULL
                           AND 1 <= ALL (fragmentos) AND 99999 >= ALL (fragmentos)),
    -- Una por nivel, en orden: 1 = Q, 2 = W, 3 = E, 4 = R.
    habilidades        smallint[] CHECK (cardinality(habilidades) <= 30
                           AND array_position(habilidades, NULL) IS NULL
                           AND 1 <= ALL (habilidades) AND 4 >= ALL (habilidades)),
    -- Compras y ventas, en orden: la posición i de los tres arrays es el mismo evento.
    evento_segundos    integer[] CHECK (cardinality(evento_segundos) <= 300
                           AND array_position(evento_segundos, NULL) IS NULL
                           AND 0 <= ALL (evento_segundos)),
    evento_items       integer[] CHECK (array_position(evento_items, NULL) IS NULL
                           AND 1 <= ALL (evento_items) AND 999999 >= ALL (evento_items)),
    evento_ventas      boolean[] CHECK (array_position(evento_ventas, NULL) IS NULL),
    CONSTRAINT participante_build_eventos_parejos CHECK (
        num_nulls(evento_segundos, evento_items, evento_ventas) IN (0, 3)
        AND cardinality(evento_segundos) IS NOT DISTINCT FROM cardinality(evento_items)
        AND cardinality(evento_segundos) IS NOT DISTINCT FROM cardinality(evento_ventas))
);

-- Cuándo se obtuvo el orden de compra y habilidades (al importar o por el backfill), o cuándo el
-- backfill comprobó que Riot no lo tiene. Nulo = pendiente: lo toma el backfill.
ALTER TABLE partida ADD COLUMN build_revisada_en timestamptz;
