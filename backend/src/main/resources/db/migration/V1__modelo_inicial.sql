-- Modelo inicial de GenLoL (KAN-11). Ver docs/modelo-de-datos.md.
-- Convención: tablas y columnas en español, alineadas con GLOSSARY.md.

-- ---------------------------------------------------------------------------
-- Catálogos
-- ---------------------------------------------------------------------------

CREATE TABLE region (
    codigo  varchar(8)  PRIMARY KEY,                 -- plataforma de Riot (la2, euw1, ...)
    ruteo   varchar(16) NOT NULL CHECK (ruteo IN ('americas', 'asia', 'europe', 'sea')),
    nombre  varchar(64) NOT NULL
);

CREATE TABLE cola (
    id         integer     PRIMARY KEY,              -- queueId de Riot
    nombre     varchar(64) NOT NULL,
    evaluable  boolean     NOT NULL DEFAULT false,   -- lleva Nota (Partida evaluable)
    jugadores  smallint    CHECK (jugadores > 0)     -- cantidad esperada de Participantes, si es fija
);

CREATE TABLE rol (
    codigo  varchar(8)  PRIMARY KEY,                 -- teamPosition de Riot
    nombre  varchar(32) NOT NULL
);

CREATE TABLE metrica (
    codigo  varchar(32) PRIMARY KEY,
    nombre  varchar(64) NOT NULL
);

-- ---------------------------------------------------------------------------
-- Jugadores y Partidas
-- ---------------------------------------------------------------------------

CREATE TABLE perfil (
    id                    bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    puuid                 varchar(78) NOT NULL UNIQUE,  -- identidad estable de la cuenta (global en Riot)
    region_codigo         varchar(8)  NOT NULL REFERENCES region (codigo),
    nombre_juego          varchar(32) NOT NULL,         -- Riot ID: Nombre
    etiqueta              varchar(8)  NOT NULL,         -- Riot ID: TAG
    ultima_actualizacion  timestamptz,                  -- última Actualización exitosa (cooldown)
    creado_en             timestamptz NOT NULL DEFAULT now(),
    actualizado_en        timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX perfil_riot_id_idx ON perfil (lower(nombre_juego), lower(etiqueta));
-- Purga de Perfiles inactivos por antigüedad.
CREATE INDEX perfil_ultima_actualizacion_idx ON perfil (ultima_actualizacion);

CREATE TABLE partida (
    id                 bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    riot_id            varchar(32) NOT NULL UNIQUE,    -- matchId de Riot (LA2_123...)
    region_codigo      varchar(8)  NOT NULL REFERENCES region (codigo),
    cola_id            integer     NOT NULL REFERENCES cola (id),
    inicio             timestamptz NOT NULL,
    duracion_segundos  integer     NOT NULL CHECK (duracion_segundos >= 0),
    version_juego      varchar(32) NOT NULL,
    es_remake          boolean     NOT NULL DEFAULT false,
    creado_en          timestamptz NOT NULL DEFAULT now()
);

-- Retención por antigüedad e historial de un Perfil ordenado por fecha.
CREATE INDEX partida_inicio_idx ON partida (inicio);

CREATE TABLE participante (
    id                 bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    partida_id         bigint      NOT NULL REFERENCES partida (id) ON DELETE CASCADE,
    perfil_id          bigint      NOT NULL REFERENCES perfil (id),
    equipo             smallint    NOT NULL,
    rol                varchar(8)  REFERENCES rol (codigo),  -- nulo si Riot no informa el Rol
    campeon_id         integer     NOT NULL,
    gano               boolean     NOT NULL,
    abandono           boolean     NOT NULL DEFAULT false,
    segundo_salida     integer     CHECK (segundo_salida >= 0),
    asesinatos         smallint    NOT NULL CHECK (asesinatos >= 0),
    muertes            smallint    NOT NULL CHECK (muertes >= 0),
    asistencias        smallint    NOT NULL CHECK (asistencias >= 0),
    cs                 integer     NOT NULL CHECK (cs >= 0),
    oro                integer     NOT NULL CHECK (oro >= 0),
    dano_campeones     integer     NOT NULL CHECK (dano_campeones >= 0),
    puntaje_vision     integer     NOT NULL CHECK (puntaje_vision >= 0),
    dano_objetivos     integer     NOT NULL CHECK (dano_objetivos >= 0),
    torres             smallint    NOT NULL CHECK (torres >= 0),
    dragones           smallint    NOT NULL CHECK (dragones >= 0),
    barones            smallint    NOT NULL CHECK (barones >= 0),
    UNIQUE (partida_id, perfil_id),
    CHECK (abandono OR segundo_salida IS NULL)
);

CREATE INDEX participante_perfil_idx ON participante (perfil_id);

-- Una Partida de una cola con cantidad fija de jugadores debe tener exactamente esa cantidad
-- de Participantes. Se verifica al confirmar la transacción (la importación inserta todo junto),
-- tanto si cambian los Participantes como si se crea la Partida o cambia su cola.
CREATE FUNCTION verificar_cantidad_participantes(p_partida bigint) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    v_esperado  smallint;
    v_actual    integer;
BEGIN
    SELECT c.jugadores INTO v_esperado
      FROM partida p JOIN cola c ON c.id = p.cola_id
     WHERE p.id = p_partida;

    IF v_esperado IS NULL THEN       -- cola sin cantidad fija o Partida ya eliminada
        RETURN;
    END IF;

    SELECT count(*) INTO v_actual FROM participante WHERE partida_id = p_partida;
    IF v_actual <> v_esperado THEN
        RAISE EXCEPTION 'La Partida % tiene % Participantes y su cola exige %', p_partida, v_actual, v_esperado
            USING ERRCODE = 'check_violation';
    END IF;
END;
$$;

CREATE FUNCTION participante_verificar_cantidad() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        PERFORM verificar_cantidad_participantes(NEW.partida_id);
    ELSIF TG_OP = 'DELETE' THEN
        PERFORM verificar_cantidad_participantes(OLD.partida_id);
    ELSE                              -- UPDATE de partida_id: revisar la de origen y la de destino
        PERFORM verificar_cantidad_participantes(OLD.partida_id);
        PERFORM verificar_cantidad_participantes(NEW.partida_id);
    END IF;
    RETURN NULL;
END;
$$;

CREATE FUNCTION partida_verificar_cantidad() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM verificar_cantidad_participantes(NEW.id);
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER participante_cantidad
    AFTER INSERT OR DELETE OR UPDATE OF partida_id ON participante
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION participante_verificar_cantidad();

CREATE CONSTRAINT TRIGGER partida_cantidad
    AFTER INSERT OR UPDATE OF cola_id ON partida
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION partida_verificar_cantidad();

-- Partida marcada: se deriva de los Participantes, no se guarda (evita inconsistencias).
CREATE VIEW partida_estado AS
SELECT p.id AS partida_id,
       EXISTS (SELECT 1 FROM participante x WHERE x.partida_id = p.id AND x.abandono) AS marcada
  FROM partida p;

-- ---------------------------------------------------------------------------
-- Evaluación
-- ---------------------------------------------------------------------------

CREATE TABLE formula_version (
    id         smallint    GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo     varchar(16) NOT NULL UNIQUE,            -- v1, v1.1, ...
    vigente    boolean     NOT NULL DEFAULT false,
    creada_en  timestamptz NOT NULL DEFAULT now()
);

-- A lo sumo una versión vigente.
CREATE UNIQUE INDEX formula_version_vigente_idx ON formula_version (vigente) WHERE vigente;

CREATE TABLE formula_peso (
    formula_version_id  smallint     NOT NULL REFERENCES formula_version (id),
    rol                 varchar(8)   NOT NULL REFERENCES rol (codigo),
    metrica_codigo      varchar(32)  NOT NULL REFERENCES metrica (codigo),
    peso                numeric(5,2) NOT NULL CHECK (peso >= 0 AND peso <= 100),
    PRIMARY KEY (formula_version_id, rol, metrica_codigo)
);

-- Nota (si corresponde) y Puesto de un Participante para una versión de la Fórmula.
-- Un Abandono tiene Puesto pero no Nota.
CREATE TABLE evaluacion (
    participante_id     bigint       NOT NULL REFERENCES participante (id) ON DELETE CASCADE,
    formula_version_id  smallint     NOT NULL REFERENCES formula_version (id),
    nota                numeric(4,2) CHECK (nota >= 0 AND nota <= 10),
    puesto              smallint     NOT NULL CHECK (puesto >= 1),  -- tope: Participantes de la Partida (ver verificar_puesto)
    calculada_en        timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (participante_id, formula_version_id)
);

CREATE INDEX evaluacion_formula_version_idx ON evaluacion (formula_version_id);

-- El Puesto no puede superar la cantidad de Participantes de la Partida (10 en 5v5, 16 en Arena).
CREATE FUNCTION verificar_puesto() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_total integer;
BEGIN
    SELECT count(*) INTO v_total
      FROM participante x
     WHERE x.partida_id = (SELECT partida_id FROM participante WHERE id = NEW.participante_id);
    IF NEW.puesto > v_total THEN
        RAISE EXCEPTION 'Puesto % mayor que los % Participantes de la Partida', NEW.puesto, v_total
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER evaluacion_puesto
    AFTER INSERT OR UPDATE OF puesto, participante_id ON evaluacion
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION verificar_puesto();

CREATE TABLE desglose (
    participante_id     bigint        NOT NULL,
    formula_version_id  smallint      NOT NULL,
    metrica_codigo      varchar(32)   NOT NULL REFERENCES metrica (codigo),
    valor               numeric(12,4) NOT NULL,   -- valor del jugador
    referencia          numeric(12,4) NOT NULL,   -- referencia de los otros jugadores
    clasificacion       varchar(12)   CHECK (clasificacion IN ('FORTALEZA', 'PUNTO_DEBIL')),
    PRIMARY KEY (participante_id, formula_version_id, metrica_codigo),
    FOREIGN KEY (participante_id, formula_version_id)
        REFERENCES evaluacion (participante_id, formula_version_id) ON DELETE CASCADE
);

-- ---------------------------------------------------------------------------
-- Mantenimiento de actualizado_en
-- ---------------------------------------------------------------------------

CREATE FUNCTION marcar_actualizado() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.actualizado_en := now();
    RETURN NEW;
END;
$$;

CREATE TRIGGER perfil_actualizado
    BEFORE UPDATE ON perfil
    FOR EACH ROW EXECUTE FUNCTION marcar_actualizado();
