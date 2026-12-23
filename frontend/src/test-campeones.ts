/** Cuerpo de GET /campeones/{id}/estadisticas para los tests (KAN-110). */
export function estadisticas(cambios: Record<string, unknown> = {}) {
  return {
    campeonId: 103,
    rol: 'MIDDLE',
    tier: null,
    region: null,
    partidas: 40,
    victorias: 22,
    winrate: 55,
    partidasMuestra: 25,
    pickRate: 8,
    basePickRate: 1500,
    banRate: 12.5,
    partidasConBaneo: 25,
    partidasConDatoDeBaneos: 200,
    motivoSinBanRate: null,
    categoria: { letra: 'A', puntaje: 71.4, campeonesComparados: 24, usaBanRate: true, motivo: null },
    posiciones: ['TOP', 'JUNGLE', 'MIDDLE', 'BOTTOM', 'UTILITY'].map((rol) => ({ rol, partidas: rol === 'MIDDLE' ? 40 : 0 })),
    runas: {
      partidas: 18,
      victorias: 11,
      winrate: 61.1,
      partidasConDato: 37,
      estiloPrincipal: 8100,
      principales: [8112, 8139, 8138, 8135],
      estiloSecundario: 8200,
      secundarias: [8226, 8210],
      fragmentos: [5008, 5008, 5011],
    },
    hechizos: { partidas: 30, victorias: 17, winrate: 56.7, partidasConDato: 36, hechizo1: 4, hechizo2: 14 },
    habilidades: {
      partidas: 25,
      victorias: 13,
      winrate: 52,
      partidasConDato: 35,
      prioridad: [1, 3, 2],
      niveles: [1, 3, 2, 1, 1, 4, 1, 3, 1, 3, 4, 3, 3, 2, 2, 4, 2, null],
    },
    items: {
      iniciales: { partidas: 22, victorias: 12, winrate: 54.5, partidasConDato: 34, items: [1056, 2003, 2003] },
      completosDisponibles: true,
      cores: {
        partidasConDato: 31,
        opciones: [
          { items: [6655, 3020, 4645], partidas: 12, victorias: 8, winrate: 66.7 },
          { items: [6655, 4645, 3020], partidas: 7, victorias: 3, winrate: 42.9 },
          { items: [3020, 6655, 3089], partidas: 1, victorias: 0, winrate: 0 },
        ],
      },
      opciones: [
        { posicion: 4, partidasConDato: 28, items: [{ item: 3089, partidas: 20, victorias: 12, winrate: 60 }] },
        { posicion: 5, partidasConDato: 14, items: [{ item: 3157, partidas: 6, victorias: 3, winrate: 50 }] },
        { posicion: 6, partidasConDato: 0, items: [] },
      ],
      caminos: [
        { item: 6655, partidas: 21, partidasConDato: 30, componentes: [3145, 1052, 1052] },
        { item: 3020, partidas: 14, partidasConDato: 29, componentes: [1001] },
        { item: 4645, partidas: 1, partidasConDato: 1, componentes: [] },
        { item: 3089, partidas: 20, partidasConDato: 22, componentes: [] },
      ],
    },
    ...cambios,
  }
}

const vacio = { partidas: 0, victorias: 0, winrate: null, partidasConDato: 0 }

/** Sin ninguna partida: todos los bloques en cero. */
export const sinDatos = () =>
  estadisticas({
    rol: null,
    partidas: 0,
    victorias: 0,
    winrate: null,
    partidasMuestra: 0,
    pickRate: null,
    basePickRate: 0,
    banRate: null,
    partidasConBaneo: 0,
    partidasConDatoDeBaneos: 0,
    motivoSinBanRate: 'SIN_DATOS',
    categoria: { letra: null, puntaje: null, campeonesComparados: 0, usaBanRate: false, motivo: 'MUESTRA_INSUFICIENTE' },
    runas: { ...vacio, estiloPrincipal: null, principales: null, estiloSecundario: null, secundarias: null, fragmentos: null },
    hechizos: { ...vacio, hechizo1: null, hechizo2: null },
    habilidades: { ...vacio, prioridad: null, niveles: null },
    items: {
      iniciales: { ...vacio, items: null },
      completosDisponibles: true,
      cores: { partidasConDato: 0, opciones: [] },
      opciones: [4, 5, 6].map((posicion) => ({ posicion, partidasConDato: 0, items: [] })),
      caminos: [],
    },
  })
