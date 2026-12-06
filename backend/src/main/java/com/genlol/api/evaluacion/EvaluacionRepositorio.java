package com.genlol.api.evaluacion;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class EvaluacionRepositorio {

    private final JdbcClient jdbc;

    EvaluacionRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Partidas que llevan Nota: cola evaluable, sin Remake y con Participantes. */
    private static final String PARTIDAS_EVALUABLES = """
              FROM partida p JOIN cola c ON c.id = p.cola_id
             WHERE c.evaluable AND NOT p.es_remake
               AND EXISTS (SELECT 1 FROM participante x WHERE x.partida_id = p.id)
               AND NOT EXISTS (SELECT 1 FROM participante x
                                 JOIN evaluacion e ON e.participante_id = x.id AND e.formula_version_id = :version
                                WHERE x.partida_id = p.id)""";

    /** Versión con la que se leen las Notas: la recalculada más reciente (KAN-19). */
    private static final String VERSION_DE_LECTURA = """
            SELECT id FROM formula_version WHERE recalculada_en IS NOT NULL
             ORDER BY recalculada_en DESC, id DESC LIMIT 1""";

    Optional<Formula> formulaVigente() {
        return jdbc.sql("SELECT id FROM formula_version WHERE vigente").query(Short.class).optional()
                .flatMap(this::formula);
    }

    /** Fórmula de la versión de lectura; durante un recálculo, la anterior a la vigente. */
    Optional<Formula> formulaDeLectura() {
        return versionDeLectura().flatMap(this::formula);
    }

    Optional<Short> versionDeLectura() {
        return jdbc.sql(VERSION_DE_LECTURA).query(Short.class).optional();
    }

    /** Partidas evaluables sin Evaluación con {@code version}, por id ascendente desde {@code despuesDe}. */
    List<Long> partidasSinEvaluar(short version, long despuesDe, int lote) {
        return jdbc.sql("SELECT p.id " + PARTIDAS_EVALUABLES + " AND p.id > :despues ORDER BY p.id LIMIT :lote")
                .param("version", version).param("despues", despuesDe).param("lote", lote)
                .query(Long.class).list();
    }

    /** Chequeo barato para el arranque: corta en la primera pendiente. */
    boolean hayPartidasSinEvaluar(short version) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 " + PARTIDAS_EVALUABLES + ")").param("version", version)
                .query(Boolean.class).single();
    }

    long contarPartidasSinEvaluar(short version) {
        return jdbc.sql("SELECT count(*) " + PARTIDAS_EVALUABLES).param("version", version).query(Long.class).single();
    }

    /** Publica la versión para lectura, solo si sigue vigente. */
    boolean marcarRecalculada(short version) {
        return jdbc.sql("UPDATE formula_version SET recalculada_en = now() WHERE id = :version AND vigente")
                .param("version", version).update() == 1;
    }

    private Optional<Formula> formula(short versionId) {
        record Fila(short id, String codigo, String rol, String metrica, double peso) {
        }
        List<Fila> filas = jdbc.sql("""
                        SELECT v.id, v.codigo, p.rol, p.metrica_codigo, p.peso
                          FROM formula_version v JOIN formula_peso p ON p.formula_version_id = v.id
                         WHERE v.id = :id""")
                .param("id", versionId)
                .query((rs, n) -> new Fila(rs.getShort("id"), rs.getString("codigo"), rs.getString("rol"),
                        rs.getString("metrica_codigo"), rs.getDouble("peso")))
                .list();
        if (filas.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Map<Metrica, Double>> pesos = new HashMap<>();
        for (Fila f : filas) {
            pesos.computeIfAbsent(f.rol(), r -> new EnumMap<>(Metrica.class)).put(Metrica.valueOf(f.metrica()), f.peso());
        }
        return Optional.of(new Formula(filas.getFirst().id(), filas.getFirst().codigo(), pesos));
    }

    Optional<DatosPartida> datosDePartida(long partidaId) {
        record Cabecera(boolean evaluable, boolean remake, int duracion) {
        }
        Optional<Cabecera> cabecera = jdbc.sql("""
                        SELECT c.evaluable, p.es_remake, p.duracion_segundos
                          FROM partida p JOIN cola c ON c.id = p.cola_id WHERE p.id = :id""")
                .param("id", partidaId)
                .query((rs, n) -> new Cabecera(rs.getBoolean("evaluable"), rs.getBoolean("es_remake"),
                        rs.getInt("duracion_segundos")))
                .optional();
        return cabecera.map(c -> new DatosPartida(partidaId, c.evaluable(), c.remake(), c.duracion(), jdbc.sql("""
                        SELECT id, equipo, rol, abandono, segundo_salida, asesinatos, muertes, asistencias, cs, oro,
                               dano_campeones, puntaje_vision, dano_objetivos
                          FROM participante WHERE partida_id = :id ORDER BY id""")
                .param("id", partidaId)
                .query((rs, n) -> new DatosPartida.Participante(rs.getLong("id"), rs.getShort("equipo"),
                        rs.getString("rol"), rs.getBoolean("abandono"), (Integer) rs.getObject("segundo_salida"),
                        rs.getInt("asesinatos"), rs.getInt("muertes"), rs.getInt("asistencias"), rs.getInt("cs"),
                        rs.getInt("oro"), rs.getInt("dano_campeones"), rs.getInt("puntaje_vision"),
                        rs.getInt("dano_objetivos")))
                .list()));
    }

    /** Upsert: volver a evaluar con la misma versión reemplaza Nota, Puesto y Desglose. */
    void guardar(short formulaVersionId, List<MotorDeEvaluacion.Evaluacion> evaluaciones) {
        for (MotorDeEvaluacion.Evaluacion e : evaluaciones) {
            jdbc.sql("""
                            INSERT INTO evaluacion (participante_id, formula_version_id, nota, puesto)
                            VALUES (:participante, :version, :nota, :puesto)
                            ON CONFLICT (participante_id, formula_version_id)
                            DO UPDATE SET nota = EXCLUDED.nota, puesto = EXCLUDED.puesto, calculada_en = now()""")
                    .param("participante", e.participanteId()).param("version", formulaVersionId)
                    .param("nota", e.nota()).param("puesto", e.puesto())
                    .update();
            // clasificacion (V1) queda sin uso: las Fortalezas y Puntos débiles son rasgos de estilo
            // (épica de rasgos), desligados de la Nota.
            e.desglose().forEach((metrica, d) -> jdbc.sql("""
                            INSERT INTO desglose (participante_id, formula_version_id, metrica_codigo, valor, referencia)
                            VALUES (:participante, :version, :metrica, :valor, :referencia)
                            ON CONFLICT (participante_id, formula_version_id, metrica_codigo)
                            DO UPDATE SET valor = EXCLUDED.valor, referencia = EXCLUDED.referencia""")
                    .param("participante", e.participanteId()).param("version", formulaVersionId)
                    .param("metrica", metrica.name()).param("valor", d.valor()).param("referencia", d.referencia())
                    .update());
        }
    }
}
