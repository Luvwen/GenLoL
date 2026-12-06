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
