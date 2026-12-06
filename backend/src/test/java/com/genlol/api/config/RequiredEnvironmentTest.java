package com.genlol.api.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class RequiredEnvironmentTest {

    private static Map<String, String> completo() {
        var env = new HashMap<String, String>();
        RequiredEnvironment.VARIABLES.forEach(name -> env.put(name, "valor"));
        return env;
    }

    @Test
    void noFallaConTodasLasVariables() {
        assertThatCode(() -> RequiredEnvironment.verify(completo())).doesNotThrowAnyException();
    }

    @Test
    void listaTodasLasVariablesQueFaltan() {
        var env = completo();
        env.remove("DB_URL");
        env.put("RIOT_API_KEY", "  ");

        assertThatThrownBy(() -> RequiredEnvironment.verify(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_URL")
                .hasMessageContaining("RIOT_API_KEY")
                .hasMessageNotContaining("DB_PASSWORD");
    }
}
