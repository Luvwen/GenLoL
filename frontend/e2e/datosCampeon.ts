import type { Page } from '@playwright/test'

/* Data Dragon y API simulados de la página del campeón (KAN-110): nada sale a la red. */

// PNG liso de 8x8.
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAgAAAAICAIAAABLbSncAAAAEUlEQVR4nGPwiq3CihiGlgQAL2xIQbUbghwAAAAASUVORK5CYII=', 'base64')

const imagen = (full: string) => ({ image: { full } })
const runa = (id: number) => ({ id, name: `Runa ${id}`, icon: `perk-images/${id}.png` })
const arbol = (id: number, name: string, slots: number[][]) => ({ ...runa(id), name, slots: slots.map((s) => ({ runes: s.map(runa) })) })

const RECURSOS: [string, unknown][] = [
  ['versions.json', ['26.23.1']],
  ['champion.json', { data: { Ahri: { key: '103', id: 'Ahri', name: 'Ahri' } } }],
  ['champion/Ahri.json', { data: { Ahri: { spells: ['Orbe', 'Fuego', 'Encanto', 'Impulso'].map((name, i) => ({ name, ...imagen(`A${i}.png`) })) } } }],
  [
    'item.json',
    { data: Object.fromEntries([1056, 2003, 6655, 3020, 4645, 3089, 3157, 1001, 1052, 3145, 3802, 3191].map((id) => [id, { name: `Objeto ${id}`, ...imagen(`${id}.png`) }])) },
  ],
  ['summoner.json', { data: { F: { key: '4', name: 'Destello', ...imagen('f.png') }, I: { key: '14', name: 'Prender', ...imagen('i.png') } } }],
  [
    'runesReforged.json',
    [
      arbol(8100, 'Dominación', [[8112, 8124, 8128, 9923], [8126, 8139, 8143], [8136, 8120, 8138], [8135, 8105, 8106]]),
      arbol(8200, 'Brujería', [[8214, 8229, 8230], [8224, 8226, 8275], [8210, 8234, 8233], [8237, 8232, 8236]]),
    ],
  ],
]

const sinBanRate = { banRate: null, partidasConBaneo: null, partidasConDatoDeBaneos: null, motivoSinBanRate: 'FILTRO_DE_RANGO' }
const vacio = { partidas: 0, victorias: 0, winrate: null, partidasConDato: 0 }

export function estadisticas(consulta: URLSearchParams) {
  const base = { campeonId: 103, rol: consulta.get('rol') ?? 'MIDDLE', tier: consulta.get('tier'), region: consulta.get('region') }
  // Hierro: la combinación sin ninguna partida.
  if (consulta.get('tier') === 'IRON') {
    return {
      ...base,
      partidas: 0,
      victorias: 0,
      winrate: null,
      partidasMuestra: 0,
      ...sinBanRate,
      pickRate: null,
      basePickRate: 0,
      categoria: { letra: null, puntaje: null, campeonesComparados: 0, usaBanRate: false, motivo: 'MUESTRA_INSUFICIENTE' },
      runas: vacio,
      hechizos: vacio,
      habilidades: vacio,
      items: {
        iniciales: vacio,
        completosDisponibles: true,
        cores: { partidasConDato: 0, opciones: [] },
        opciones: [4, 5, 6].map((posicion) => ({ posicion, partidasConDato: 0, items: [] })),
        caminos: [],
      },
    }
  }
  return {
    ...base,
    partidas: 1240,
    victorias: 652,
    winrate: 52.6,
    partidasMuestra: 830,
    pickRate: 11.8,
    basePickRate: 10482,
    // Con filtro de rango la API no informa el ban rate y la categoría va sin él.
    ...(consulta.get('tier')
      ? sinBanRate
      : { banRate: 23.4, partidasConBaneo: 1804, partidasConDatoDeBaneos: 7710, motivoSinBanRate: null }),
    categoria: { letra: 'S', puntaje: 84.6, campeonesComparados: 47, usaBanRate: !consulta.get('tier'), motivo: null },
    runas: {
      partidas: 618,
      victorias: 336,
      winrate: 54.4,
      partidasConDato: 1102,
      estiloPrincipal: 8100,
      principales: [8112, 8139, 8138, 8135],
      estiloSecundario: 8200,
      secundarias: [8226, 8210],
      fragmentos: [5008, 5008, 5011],
    },
    hechizos: { partidas: 902, victorias: 478, winrate: 53, partidasConDato: 1188, hechizo1: 4, hechizo2: 14 },
    habilidades: {
      partidas: 344,
      victorias: 190,
      winrate: 55.2,
      partidasConDato: 1096,
      prioridad: [1, 2, 3],
      niveles: [1, 3, 2, 1, 1, 4, 1, 2, 1, 2, 4, 2, 2, 3, 3, 4, 3, 3],
    },
    items: {
      iniciales: { partidas: 731, victorias: 387, winrate: 52.9, partidasConDato: 1088, items: [1056, 2003, 2003] },
      completosDisponibles: true,
      cores: {
        partidasConDato: 903,
        opciones: [
          { items: [6655, 3020, 4645], partidas: 214, victorias: 125, winrate: 58.4 },
          { items: [6655, 4645, 3020], partidas: 131, victorias: 68, winrate: 51.9 },
          { items: [3020, 6655, 3157], partidas: 17, victorias: 8, winrate: 47.1 },
        ],
      },
      opciones: [
        {
          posicion: 4,
          partidasConDato: 640,
          items: [
            { item: 3089, partidas: 288, victorias: 170, winrate: 59 },
            { item: 3157, partidas: 190, victorias: 99, winrate: 52.1 },
          ],
        },
        { posicion: 5, partidasConDato: 310, items: [{ item: 3157, partidas: 96, victorias: 52, winrate: 54.2 }] },
        { posicion: 6, partidasConDato: 21, items: [{ item: 3089, partidas: 9, victorias: 6, winrate: 66.7 }] },
      ],
      caminos: [
        // El más largo que se ve en la práctica: ocupa más de un renglón.
        { item: 6655, partidas: 388, partidasConDato: 1012, componentes: [1052, 1052, 3145, 3802, 1052, 3191, 1052, 3802] },
        { item: 3020, partidas: 702, partidasConDato: 1090, componentes: [1001] },
        { item: 4645, partidas: 96, partidasConDato: 411, componentes: [3145, 1052] },
        { item: 3157, partidas: 12, partidasConDato: 38, componentes: [] },
      ],
    },
  }
}

/** Simula Data Dragon, la API de estadísticas y el health. Devuelve las consultas que llegaron a la API. */
export async function simularCampeon(page: Page) {
  const consultas: string[] = []
  await page.route('https://ddragon.leagueoflegends.com/**', (r) => {
    const url = r.request().url()
    const recurso = RECURSOS.find(([fin]) => url.endsWith(`/${fin}`))
    return recurso ? r.fulfill({ json: recurso[1] }) : r.fulfill({ status: 200, contentType: 'image/png', body: PNG })
  })
  await page.route('**/health', (r) => r.fulfill({ json: { status: 'UP' } }))
  await page.route('**/campeones/*/estadisticas**', (r) => {
    const consulta = new URL(r.request().url()).searchParams
    consultas.push(consulta.toString())
    return r.fulfill({ json: estadisticas(consulta) })
  })
  return consultas
}

/** Todas las imágenes cargadas, también las diferidas que quedan fuera de la primera pantalla. */
export const imagenesCargadas = (page: Page) =>
  page.evaluate(() =>
    [...document.images]
      .map((i) => {
        i.loading = 'eager'
        return i.complete && i.naturalWidth > 0
      })
      .every(Boolean),
  )
