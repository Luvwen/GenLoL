-- Rango de los Perfiles buscados, temporadas e ícono/nivel (KAN-39).

-- Temporadas de ranked: catálogo con fechas. Una temporada sin fin es la vigente (a lo sumo una).
-- El rango final de una temporada se deriva de rango_registro (último registro antes del fin):
-- no se guarda aparte.
CREATE TABLE temporada (
    codigo  varchar(16) PRIMARY KEY,
    nombre  varchar(64) NOT NULL,
    inicio  timestamptz NOT NULL,
    fin     timestamptz,
    CHECK (fin IS NULL OR fin > inicio)
);

CREATE UNIQUE INDEX temporada_vigente_idx ON temporada ((true)) WHERE fin IS NULL;

-- GenLoL registra rangos desde este cambio en adelante, así que solo hace falta la temporada en
-- curso. Fuente del inicio: el split 3 de 2026 arrancó el 29/07/2026, con el parche que lanzó el
-- modo Classic (EsportsTales, "League of Legends Season Start and End date"; coincide con el anuncio
-- de Riot del modo Classic para el 29/07/2026). Riot todavía no publicó el cierre (se espera para
-- principios de enero de 2027): queda sin fin y se cierra con una migración nueva, que también
-- agrega la temporada siguiente, cuando Riot lo anuncie.
INSERT INTO temporada (codigo, nombre, inicio, fin) VALUES
    ('2026-S3', 'Temporada 2026 · Split 3', '2026-07-29 00:00:00+00', NULL);

-- Tiers de Riot, en orden (sirve para comparar y para el pico del gráfico de LP).
CREATE TABLE tier (
    codigo         varchar(16) PRIMARY KEY,   -- valor de Riot (IRON ... CHALLENGER)
    orden          smallint    NOT NULL UNIQUE,
    con_division   boolean     NOT NULL       -- de MASTER para arriba no hay divisiones
);

INSERT INTO tier (codigo, orden, con_division) VALUES
    ('IRON', 1, true),
    ('BRONZE', 2, true),
    ('SILVER', 3, true),
    ('GOLD', 4, true),
    ('PLATINUM', 5, true),
    ('EMERALD', 6, true),
    ('DIAMOND', 7, true),
    ('MASTER', 8, false),
    ('GRANDMASTER', 9, false),
    ('CHALLENGER', 10, false);

-- Historial de rango de un Perfil buscado, por cola. Se inserta en cada búsqueda o Actualización
-- solo si algo cambió respecto del último registro de esa cola.
CREATE TABLE rango_registro (
    id             bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    perfil_id      bigint      NOT NULL REFERENCES perfil (id),
    cola_id        integer     NOT NULL REFERENCES cola (id),
    tier_codigo    varchar(16) NOT NULL REFERENCES tier (codigo),
    division       varchar(3)  CHECK (division IN ('I', 'II', 'III', 'IV')),
    lp             integer     NOT NULL CHECK (lp >= 0),
    victorias      integer     NOT NULL CHECK (victorias >= 0),
    derrotas       integer     NOT NULL CHECK (derrotas >= 0),
    registrado_en  timestamptz NOT NULL DEFAULT now()
);

-- Último registro por Perfil y cola, y la serie de LP de un período.
CREATE INDEX rango_registro_perfil_cola_fecha_idx ON rango_registro (perfil_id, cola_id, registrado_en DESC);

-- Ícono y nivel del Perfil: los de su Partida más reciente guardada (Match-v5, sin llamadas extra).
ALTER TABLE perfil
    ADD COLUMN icono_id         integer CHECK (icono_id BETWEEN 0 AND 100000),
    ADD COLUMN nivel_invocador  integer CHECK (nivel_invocador BETWEEN 1 AND 10000);
