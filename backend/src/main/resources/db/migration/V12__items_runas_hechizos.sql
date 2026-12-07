-- Ítems, hechizos, runas, nivel de campeón y objetivos por equipo (KAN-45). Solo hacia adelante y
-- solo para Partidas nuevas: las ya guardadas quedan con nulos y sin filas hijas (sin backfill).

-- Datos de un valor por Participante: columnas nulables (nulo = Partida vieja o dato que Riot no
-- mandó o no cerraba). Los ids son de los catálogos de Data Dragon.
ALTER TABLE participante
    ADD COLUMN hechizo1           integer  CHECK (hechizo1 BETWEEN 1 AND 99999),
    ADD COLUMN hechizo2           integer  CHECK (hechizo2 BETWEEN 1 AND 99999),
    ADD COLUMN runa_principal     integer  CHECK (runa_principal BETWEEN 1 AND 99999),
    ADD COLUMN estilo_secundario  integer  CHECK (estilo_secundario BETWEEN 1 AND 99999),
    ADD COLUMN nivel_campeon      smallint CHECK (nivel_campeon BETWEEN 1 AND 30);

-- Ítems: tabla hija (1FN), una fila por slot ocupado. Slots 0-5 = ítems, 6 = baratija. Un slot
-- vacío (Riot manda 0) no tiene fila. Se borra con su Participante, que se borra con su Partida.
CREATE TABLE participante_item (
    participante_id  bigint   NOT NULL REFERENCES participante (id) ON DELETE CASCADE,
    slot             smallint NOT NULL CHECK (slot BETWEEN 0 AND 6),
    item_id          integer  NOT NULL CHECK (item_id BETWEEN 1 AND 99999),
    PRIMARY KEY (participante_id, slot)
);

-- Objetivos de cada equipo en la Partida. El resultado y las kills del equipo no van acá: se
-- derivan de sus Participantes (3FN). Un conteo nulo = Riot no lo mandó o no cerraba.
CREATE TABLE equipo_partida (
    partida_id   bigint   NOT NULL REFERENCES partida (id) ON DELETE CASCADE,
    equipo       smallint NOT NULL CHECK (equipo > 0),
    torres       smallint CHECK (torres BETWEEN 0 AND 1000),
    inhibidores  smallint CHECK (inhibidores BETWEEN 0 AND 1000),
    dragones     smallint CHECK (dragones BETWEEN 0 AND 1000),
    heraldos     smallint CHECK (heraldos BETWEEN 0 AND 1000),
    barones      smallint CHECK (barones BETWEEN 0 AND 1000),
    PRIMARY KEY (partida_id, equipo)
);
