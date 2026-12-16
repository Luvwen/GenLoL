package com.genlol.api.apex;

import java.util.List;

import com.genlol.api.riot.Plataforma;

/** Lo publicado de una región: Solo/Duo y Flex cruzados por PUUID. */
public record SnapshotApex(Plataforma region, EstadoColaApex solo, EstadoColaApex flex, List<JugadorApex> jugadores) {
}
