package com.genlol.api.campeones;

import java.util.List;

/**
 * Los datos de una Partida del campeón que usan los bloques de las estadísticas. Todo salvo {@code gano} puede ser
 * nulo: sin dato. Las listas vienen en el orden guardado.
 *
 * @param habilidades una por nivel: 1 = Q, 2 = W, 3 = E, 4 = R
 */
record FilaCampeon(boolean gano, Integer hechizo1, Integer hechizo2, Integer estiloPrincipal, List<Integer> principales,
        Integer estiloSecundario, List<Integer> secundarias, List<Integer> fragmentos, List<Integer> habilidades) {
}
