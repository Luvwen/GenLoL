package com.genlol.api.campeones;

import java.util.function.Consumer;

/** Los bloques de las estadísticas, alimentados fila a fila: no guarda las filas. */
final class AcumuladorBloques implements Consumer<FilaCampeon> {

    private final AcumuladorRunas runas = new AcumuladorRunas();
    private final AcumuladorHechizos hechizos = new AcumuladorHechizos();
    private final AcumuladorHabilidades habilidades = new AcumuladorHabilidades();

    @Override
    public void accept(FilaCampeon fila) {
        runas.agregar(fila);
        hechizos.agregar(fila);
        habilidades.agregar(fila);
    }

    Estadisticas.Runas runas() {
        return runas.resultado();
    }

    Estadisticas.Hechizos hechizos() {
        return hechizos.resultado();
    }

    Estadisticas.Habilidades habilidades() {
        return habilidades.resultado();
    }
}
