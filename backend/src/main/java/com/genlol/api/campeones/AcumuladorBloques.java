package com.genlol.api.campeones;

import java.util.function.Consumer;

/** Los bloques de las estadísticas, alimentados fila a fila: no guarda las filas. */
final class AcumuladorBloques implements Consumer<FilaCampeon> {

    private final AcumuladorRunas runas = new AcumuladorRunas();
    private final AcumuladorHechizos hechizos = new AcumuladorHechizos();
    private final AcumuladorHabilidades habilidades = new AcumuladorHabilidades();

    private final AcumuladorItems items;

    /** @param catalogo nulo si no está disponible: de los ítems solo salen los iniciales */
    AcumuladorBloques(CatalogoItems catalogo) {
        this.items = new AcumuladorItems(catalogo);
    }

    @Override
    public void accept(FilaCampeon fila) {
        runas.agregar(fila);
        hechizos.agregar(fila);
        habilidades.agregar(fila);
        items.agregar(fila);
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

    Estadisticas.Items items() {
        return items.resultado();
    }
}
