import type { Build, Participante, Partida } from './api/partidas'
import type { PartidaResumen, Perfil } from './api/perfiles'

export function partida(cambios: Partial<PartidaResumen> = {}): PartidaResumen {
  return {
    id: 'LA2_1',
    cola: { id: 420, nombre: 'Clasificatoria Solo/Dúo', evaluable: true },
    inicio: '2026-12-01T20:00:00Z',
    duracionSegundos: 1835,
    campeonId: 103,
    rol: 'MIDDLE',
    gano: true,
    asesinatos: 8,
    muertes: 2,
    asistencias: 11,
    nota: 7.85,
    puesto: 2,
    estado: 'EVALUADA',
    marcada: false,
    ...cambios,
  }
}

export function perfil(cambios: Partial<Perfil> = {}): Perfil {
  return {
    nombre: 'Jugador Uno',
    etiqueta: 'LAS',
    region: 'la2',
    ultimaActualizacion: '2026-12-06T09:00:00Z',
    proximaActualizacion: null,
    historial: { items: [partida()], pagina: 0, tamano: 20, hayMas: false },
    ...cambios,
  }
}

const DESGLOSE = [
  { metrica: 'KDA', valor: 9.5, referencia: 3.2 },
  { metrica: 'PARTICIPACION_KILLS', valor: 0.68, referencia: 0.45 },
  { metrica: 'PORCENTAJE_DANO', valor: 0.31, referencia: 0.2 },
  { metrica: 'ORO_POR_MINUTO', valor: 452, referencia: 401 },
  { metrica: 'CS_POR_MINUTO', valor: 7.8, referencia: 5.9 },
  { metrica: 'VISION', valor: 18, referencia: 24 },
  { metrica: 'OBJETIVOS', valor: 9500, referencia: 6100 },
]

export function participante(n: number, cambios: Partial<Participante> = {}): Participante {
  return {
    nombre: n === 1 ? 'Jugador Uno' : `Jugador ${n}`,
    etiqueta: 'LAS',
    equipo: n <= 5 ? 100 : 200,
    rol: 'MIDDLE',
    campeonId: 100 + n,
    gano: n <= 5,
    abandono: false,
    asesinatos: 10 - (n % 10),
    muertes: n % 5,
    asistencias: 7,
    cs: 200 - n,
    oro: 12000 - n * 300,
    danoCampeones: 20000,
    puntajeVision: 20,
    danoObjetivos: 5000,
    nota: Math.round((9.5 - n * 0.6) * 100) / 100,
    puesto: n,
    estado: 'EVALUADA',
    desglose: DESGLOSE,
    rasgos: { estado: 'SIN_DATOS', fortalezas: [], puntosDebiles: [] },
    ...cambios,
  }
}

export function build(cambios: Partial<Build> = {}): Build {
  return {
    estiloPrincipal: 8100,
    runasPrincipales: [8112, 8139, 8138, 8135],
    runasSecundarias: [8304, 8345],
    fragmentos: [5008, 5008, 5011],
    compras: [
      { segundo: 12, itemId: 1055, venta: false },
      { segundo: 14, itemId: 2003, venta: false },
      { segundo: 310, itemId: 3089, venta: false },
      { segundo: 850, itemId: 1055, venta: true },
    ],
    habilidades: [1, 3, 2, 1, 1, 4],
    ...cambios,
  }
}

export function detalle(cambios: Partial<Partida> = {}): Partida {
  return {
    id: 'LA2_1',
    cola: { id: 420, nombre: 'Clasificatoria Solo/Dúo', evaluable: true },
    inicio: '2026-12-01T20:00:00Z',
    duracionSegundos: 1835,
    versionJuego: '26.23.1',
    remake: false,
    marcada: false,
    versionFormula: 'v1',
    participantes: Array.from({ length: 10 }, (_, i) => participante(i + 1)),
    ...cambios,
  }
}
