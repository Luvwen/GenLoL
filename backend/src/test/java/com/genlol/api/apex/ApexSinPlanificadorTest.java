package com.genlol.api.apex;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** ADR 0005: nada se refresca solo; sin cron, sin worker ni métodos asíncronos de Spring en ninguna clase. */
class ApexSinPlanificadorTest {

    @Test
    void ningunaClaseUsaScheduledEnableSchedulingNiAsync() throws Exception {
        var buscador = new ClassPathScanningCandidateComponentProvider(false);
        buscador.addIncludeFilter(new AssignableTypeFilter(Object.class));
        List<String> infractoras = new ArrayList<>();
        int revisadas = 0;
        for (var definicion : buscador.findCandidateComponents("com.genlol")) {
            Class<?> clase = Class.forName(definicion.getBeanClassName());
            revisadas++;
            if (AnnotatedElementUtils.hasAnnotation(clase, EnableScheduling.class)
                    || AnnotatedElementUtils.hasAnnotation(clase, EnableAsync.class)
                    || AnnotatedElementUtils.hasAnnotation(clase, Async.class)) {
                infractoras.add(clase.getName());
            }
            for (Method m : clase.getDeclaredMethods()) {
                if (AnnotatedElementUtils.hasAnnotation(m, Scheduled.class) || AnnotatedElementUtils.hasAnnotation(m, Async.class)) {
                    infractoras.add(clase.getName() + "#" + m.getName());
                }
            }
        }

        assertThat(revisadas).isGreaterThan(50);
        assertThat(infractoras).isEmpty();
    }
}
