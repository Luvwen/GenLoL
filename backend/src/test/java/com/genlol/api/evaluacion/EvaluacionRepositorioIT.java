package com.genlol.api.evaluacion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.genlol.api.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Carga de la Fórmula con su curva (KAN-67). Cada test deshace sus cambios. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
@Transactional
class EvaluacionRepositorioIT {

    @Autowired
    EvaluacionRepositorio repositorio;

    @Autowired
    JdbcTemplate jdbc;

    private Formula vigente(String codigo) {
        jdbc.update("UPDATE formula_version SET vigente = false WHERE vigente");
        jdbc.update("UPDATE formula_version SET vigente = true WHERE codigo = ?", codigo);
        return repositorio.formulaVigente().orElseThrow();
    }

    @Test
    void cadaFormulaSeCargaConSuCurva() {
        assertThat(vigente("v1").curva()).isEqualTo(Curva.LINEAL);
        assertThat(vigente("v2").curva()).isEqualTo(Curva.SUAVE);
    }

    /** Sin valor por defecto: una curva que este código no conoce daría Notas equivocadas. */
    @Test
    void unaCurvaDesconocidaFallaAlCargar() {
        jdbc.execute("ALTER TABLE formula_version DROP CONSTRAINT formula_version_curva_check");
        jdbc.update("UPDATE formula_version SET curva = 'FUTURA' WHERE codigo = 'v2'");

        assertThatThrownBy(() -> vigente("v2")).hasStackTraceContaining("Curva.FUTURA");
    }
}
