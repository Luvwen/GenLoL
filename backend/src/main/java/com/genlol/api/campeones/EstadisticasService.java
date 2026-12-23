package com.genlol.api.campeones;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Estadísticas de un campeón, calculadas al leer y guardadas un rato en memoria (ADR 0007). */
@Service
class EstadisticasService {

    private final CampeonesRepositorio repositorio;
    private final CacheConVencimiento<Filtros, Estadisticas> cache;

    @Autowired
    EstadisticasService(CampeonesRepositorio repositorio, CacheCampeonesProperties props) {
        this(repositorio, props, Clock.systemUTC());
    }

    EstadisticasService(CampeonesRepositorio repositorio, CacheCampeonesProperties props, Clock reloj) {
        this.repositorio = repositorio;
        this.cache = new CacheConVencimiento<>(props.maximo(), props.ttl(), reloj);
    }

    /** Sin Partidas en ningún Rol no se guarda: así ids inventados no desplazan entradas útiles. */
    Estadisticas estadisticas(Filtros filtros) {
        return cache.obtener(filtros,
                () -> CalculoEstadisticas.calcular(filtros,
                        repositorio.porRol(filtros.campeonId(), filtros.tier(), filtros.region())),
                e -> e.posiciones().stream().anyMatch(p -> p.partidas() > 0));
    }
}
