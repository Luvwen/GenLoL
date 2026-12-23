import type { Idioma } from '../i18n/idioma'

/**
 * Política de privacidad y términos de uso (KAN-26), en ES y EN con la misma estructura. Lo que se
 * declara tiene que coincidir con lo que hace la app (docs/observabilidad.md, docs/api-lectura.md):
 * si cambia el tratamiento de datos, se actualiza este texto y la fecha.
 */
export const EMAIL_CONTACTO = 'genlol.business@gmail.com'

/** Un párrafo puede incluir {email}: se muestra como enlace al correo de contacto. */
export type Seccion = { titulo: string; parrafos: string[]; lista?: string[] }
export type Documento = { titulo: string; actualizado: string; secciones: Seccion[] }
export type Documentos = { privacidad: Documento; terminos: Documento }

const es: Documentos = {
  privacidad: {
    titulo: 'Política de privacidad',
    actualizado: 'Última actualización: 23 de diciembre de 2026',
    secciones: [
      {
        titulo: 'Quiénes somos',
        parrafos: [
          'GenLoL es un sitio de análisis de partidas de League of Legends, operado desde Argentina. Esta política explica qué datos tratamos, para qué y cómo podés pedir que los eliminemos. Contacto: {email}.',
        ],
      },
      {
        titulo: 'Qué datos tratamos',
        parrafos: [
          'No hay registro ni inicio de sesión: no pedimos nombre, correo ni contraseña. Cuando alguien busca un Perfil, obtenemos de la API pública de Riot Games y guardamos:',
        ],
        lista: [
          'El Riot ID (nombre y etiqueta) y la región del Perfil.',
          'El PUUID, un identificador técnico que asigna Riot. Lo usamos internamente y no lo mostramos.',
          'El historial de partidas y sus estadísticas públicas, incluidas las de los demás participantes de cada partida.',
          'Las notas, puestos y rasgos de estilo que calculamos a partir de esas estadísticas.',
          'El rango (tier, división, puntos de liga, victorias y derrotas) del Perfil buscado y de los participantes de sus partidas, que pedimos a Riot al buscar o actualizar el Perfil y cuando alguien abre el detalle de una partida. Cada vez que lo consultamos y cambió respecto del anterior guardamos un registro nuevo: así mostramos la evolución de LP.',
          'El ícono y el nivel de invocador del Perfil, que pedimos a Riot al buscarlo o actualizarlo.',
          'De cada participante de cada partida: los objetos, las runas, los hechizos de invocador, las compras y ventas de objetos con su momento, el orden de habilidades, el daño, las centinelas y el nivel de invocador que tenía en esa partida.',
        ],
      },
      {
        titulo: 'Qué mostramos de los demás jugadores',
        parrafos: [
          'De todos los participantes, no solo del Perfil buscado: en el historial mostramos el Riot ID y el campeón; en el detalle de cada partida, además, el rango, las estadísticas, la Nota y los rasgos de estilo.',
          'Con las partidas guardadas calculamos, al momento de mostrarlas, con quién jugó el Perfil ("Jugaste con") y qué jugadores son "duo probable": los que compartieron equipo en dos o más partidas guardadas. Estas inferencias no se guardan ni usan el PUUID en lo que se muestra.',
        ],
      },
      {
        titulo: 'Ranking y jugadores que no usaron GenLoL',
        parrafos: [
          'El ranking muestra a los jugadores de los tiers más altos (Master, Grandmaster y Challenger) de las regiones disponibles en el sitio, aunque nunca hayan usado GenLoL ni nadie los haya buscado. De la API pública de Riot Games obtenemos y guardamos:',
        ],
        lista: [
          'El PUUID, que usamos internamente y no mostramos.',
          'El Riot ID (nombre y etiqueta) y el ícono de invocador.',
          'El tier, la división, los puntos de liga (LP), las victorias y derrotas en las colas Solo/Duo y Flex y otros indicadores públicos de la liga, como si está en racha.',
          'Los roles y los campeones más jugados, calculados de sus últimas 10 partidas ranked.',
        ],
      },
      {
        titulo: 'Partidas analizadas para las estadísticas de campeones',
        parrafos: [
          'De las partidas Solo/Duo que analizamos para el ranking guardamos datos de sus 10 participantes, aunque nunca hayan usado GenLoL, y los usamos para las estadísticas de campeones. De cada participante:',
          'No guardamos su Riot ID ni su PUUID. Junto con esos datos guardamos la región, el día, el parche y el identificador de la partida, con el que se podría averiguar en Riot quién la jugó.',
        ],
        lista: [
          'Campeón, posición y resultado.',
          'Tier, si está en el ranking.',
          'Runas, hechizos de invocador, orden de habilidades, y compras y ventas de objetos con su momento.',
        ],
      },
      {
        titulo: 'Datos técnicos',
        parrafos: [
          'Para limitar abusos usamos tu dirección IP en memoria durante unos minutos; no la guardamos. Los registros técnicos de nuestro servidor no incluyen Riot ID, PUUID ni la IP en claro: solo un seudónimo que no se puede revertir. El proveedor de alojamiento puede registrar la IP en sus propios registros por un tiempo breve.',
          'No usamos cookies, publicidad ni herramientas de seguimiento o analítica. Tu navegador guarda localmente el idioma, la región elegida, si la barra lateral está colapsada, tus búsquedas recientes (podés borrarlas con "Borrar recientes") y una copia de los nombres y referencias a imágenes de campeones, objetos, hechizos y runas de Data Dragon. Durante la visita guarda también, en el almacenamiento de sesión, la posición de desplazamiento de cada página. Esos datos no se nos envían.',
        ],
      },
      {
        titulo: 'Para qué los usamos',
        parrafos: [
          'Solo para mostrar el historial, el detalle de cada partida, el análisis de estilo de juego, el ranking y las estadísticas de campeones en este sitio. No vendemos ni cedemos datos y no los usamos para publicidad. De cada jugador mostramos únicamente lo descrito arriba, armado con datos de la API de Riot: no lo combinamos con datos de otras fuentes.',
          'Son datos que Riot publica a través de su API. Los tratamos por interés legítimo en ofrecer estadísticas del juego (artículo 6.1.f del RGPD) y como datos obtenidos de fuentes de acceso público (Ley 25.326 de Protección de Datos Personales de Argentina).',
        ],
      },
      {
        titulo: 'Proveedores',
        parrafos: ['Para funcionar dependemos de estos proveedores, que procesan datos fuera de Argentina, principalmente en Estados Unidos:'],
        lista: [
          'Riot Games: origen de los datos del juego. El navegador carga los nombres e imágenes de campeones, objetos, hechizos, runas, habilidades e íconos de invocador desde su servicio Data Dragon: Riot recibe tu dirección IP al servirlos, pero no la dirección de la página que estás viendo.',
          'Render: alojamiento del sitio y del servidor, en Estados Unidos.',
          'Neon: base de datos.',
        ],
      },
      {
        titulo: 'Cuánto tiempo los guardamos',
        parrafos: [
          'No hay un plazo fijo: guardamos los Perfiles, su historial de rangos y las partidas mientras el servicio los use para mostrar estadísticas, igual que otros sitios de estadísticas del juego. Los eliminamos cuando lo pide su titular o cuando Riot Games nos informa que un jugador pidió borrar sus datos.',
          'En el ranking, el tier, los LP y las victorias y derrotas se reemplazan en cada actualización. El Riot ID, el ícono, el PUUID y los roles y campeones más jugados (que se recalculan periódicamente) de los jugadores del ranking siguen la misma regla que los Perfiles: sin plazo fijo, y los eliminamos a pedido del titular o cuando Riot Games nos informa una baja.',
          'Las partidas analizadas para las estadísticas de campeones tampoco tienen un plazo fijo. Hay un tope de cantidad: al llegar, dejamos de sumar partidas nuevas.',
        ],
      },
      {
        titulo: 'Tus derechos y cómo eliminar un Perfil',
        parrafos: [
          'Podés pedir acceso, rectificación o eliminación de tus datos, u oponerte a su tratamiento, escribiendo a {email} con tu Riot ID y región. Podemos pedirte una prueba de que la cuenta es tuya. Respondemos dentro de los plazos legales.',
          'Al eliminar un Perfil borramos su registro, su historial de rangos y las partidas guardadas en las que participó, con los objetos, runas y estadísticas de cada una. Como esos datos son públicos en la API de Riot, pueden volver a guardarse si alguien busca ese Perfil o si se importan partidas de otros jugadores en las que también participó. Por ahora no podemos impedir que eso pase; si ocurre, podés volver a pedir la eliminación.',
          'Si aparecés en el ranking, podés pedir que te excluyamos o que corrijamos tus datos escribiendo a {email} con tu Riot ID y región. Como el ranking se arma con los datos públicos de Riot, mientras sigas en esos tiers podés volver a aparecer en una actualización posterior; si pasa, podés volver a pedirlo.',
          'De las partidas analizadas para las estadísticas de campeones no guardamos tu Riot ID ni tu PUUID: cuando pedís la eliminación, le pedimos a Riot la lista de tus partidas y borramos las que tengamos. Por eso la baja alcanza las partidas que Riot todavía devuelve. Como son públicas en la API de Riot, una partida que borremos puede volver a guardarse si vos u otro participante del ranking la tienen entre sus últimas partidas; si ocurre, podés volver a pedir la eliminación.',
          'La Agencia de Acceso a la Información Pública, en su carácter de órgano de control de la Ley 25.326, tiene la atribución de atender las denuncias y reclamos de quienes resulten afectados en sus derechos por incumplimiento de las normas vigentes en materia de protección de datos personales.',
        ],
      },
      {
        titulo: 'Menores',
        parrafos: [
          'El sitio no está dirigido a menores y no les pedimos datos. Los datos de juego que mostramos son los que Riot publica para cualquier cuenta.',
        ],
      },
      {
        titulo: 'Cambios',
        parrafos: ['Si cambiamos esta política, publicamos la nueva versión en esta página y actualizamos la fecha de arriba.'],
      },
    ],
  },
  terminos: {
    titulo: 'Términos de uso',
    actualizado: 'Última actualización: 6 de diciembre de 2026',
    secciones: [
      {
        titulo: 'Uso del sitio',
        parrafos: [
          'GenLoL es gratuito y se ofrece tal como está, sin garantías de disponibilidad ni de exactitud. Al usarlo aceptás estos términos.',
        ],
      },
      {
        titulo: 'Datos y análisis',
        parrafos: [
          'Los datos vienen de la API de Riot Games y pueden tener demoras, errores u omisiones. Las notas, puestos y rasgos de estilo son estimaciones propias para analizar el juego, no evaluaciones oficiales ni juicios sobre las personas.',
        ],
      },
      {
        titulo: 'Uso aceptable',
        parrafos: ['No está permitido:'],
        lista: [
          'Hacer consultas automatizadas o masivas, o intentar esquivar los límites de uso.',
          'Usar el sitio para acosar, señalar o perjudicar a otros jugadores.',
          'Intentar acceder a partes del servicio que no son públicas o afectar su funcionamiento.',
        ],
      },
      {
        titulo: 'Riot Games',
        parrafos: [
          'GenLoL no está respaldado por Riot Games y no refleja las opiniones de Riot Games ni de nadie involucrado oficialmente en la producción o gestión de las propiedades de Riot Games. Riot Games y todas las propiedades asociadas son marcas comerciales o marcas registradas de Riot Games, Inc.',
        ],
      },
      {
        titulo: 'Responsabilidad',
        parrafos: [
          'En la medida que lo permita la ley, no somos responsables por daños derivados del uso del sitio o de la imposibilidad de usarlo. Podemos cambiar o discontinuar el servicio en cualquier momento.',
        ],
      },
      {
        titulo: 'Ley aplicable y contacto',
        parrafos: [
          'Estos términos se rigen por las leyes de la República Argentina. Consultas: {email}. El tratamiento de datos se explica en la política de privacidad.',
        ],
      },
    ],
  },
}

const en: Documentos = {
  privacidad: {
    titulo: 'Privacy policy',
    actualizado: 'Last updated: December 23, 2026',
    secciones: [
      {
        titulo: 'Who we are',
        parrafos: [
          'GenLoL is a League of Legends match analysis site, operated from Argentina. This policy explains what data we process, why, and how you can ask us to delete it. Contact: {email}.',
        ],
      },
      {
        titulo: 'What data we process',
        parrafos: [
          'There is no sign-up or login: we never ask for your name, email or password. When someone searches for a profile, we fetch from the public Riot Games API and store:',
        ],
        lista: [
          'The Riot ID (name and tag) and region of the profile.',
          'The PUUID, a technical identifier assigned by Riot. We use it internally and never display it.',
          'The match history and its public statistics, including those of the other participants in each match.',
          'The ratings, ranks and play style traits we calculate from those statistics.',
          'The rank (tier, division, league points, wins and losses) of the searched profile and of the participants in its matches, which we request from Riot when the profile is searched or updated and when someone opens a match details page. Each time we fetch it and it changed since the previous one we store a new record: this is how we show LP over time.',
          'The profile icon and summoner level, which we request from Riot when the profile is searched or updated.',
          'For each participant in each match: items, runes, summoner spells, item purchases and sales with their timing, skill order, damage, wards and the summoner level they had in that match.',
        ],
      },
      {
        titulo: 'What we show about other players',
        parrafos: [
          'For every participant, not only the searched profile: in the match history we show the Riot ID and champion; in match details, also the rank, statistics, rating and play style traits.',
          'From stored matches we calculate, when displaying them, who the profile played with ("Played with") and which players are a "probable duo": those who were on the same team in two or more stored matches. These inferences are not stored and do not use the PUUID in what is shown.',
        ],
      },
      {
        titulo: 'Leaderboard and players who never used GenLoL',
        parrafos: [
          'The leaderboard shows players in the highest tiers (Master, Grandmaster and Challenger) of the regions available on the site, even if they never used GenLoL and nobody searched for them. From the public Riot Games API we fetch and store:',
        ],
        lista: [
          'The PUUID, which we use internally and never display.',
          'The Riot ID (name and tag) and summoner icon.',
          'The tier, division, league points (LP), wins and losses in the Solo/Duo and Flex queues, and other public league indicators, such as whether they are on a winning streak.',
          'The most played roles and champions, calculated from their last 10 ranked matches.',
        ],
      },
      {
        titulo: 'Matches analyzed for champion statistics',
        parrafos: [
          'From the Solo/Duo matches we analyze for the leaderboard we store data on all 10 participants, even if they never used GenLoL, and we use it for champion statistics. For each participant:',
          'We do not store their Riot ID or PUUID. Along with that data we store the region, the day, the patch and the match identifier, which could be used to find out from Riot who played it.',
        ],
        lista: [
          'Champion, position and result.',
          'Tier, if they are on the leaderboard.',
          'Runes, summoner spells, skill order, and item purchases and sales with their timing.',
        ],
      },
      {
        titulo: 'Technical data',
        parrafos: [
          'To prevent abuse we keep your IP address in memory for a few minutes; we do not store it. Our server logs do not include Riot IDs, PUUIDs or plain IP addresses: only a pseudonym that cannot be reversed. Our hosting provider may record the IP in its own logs for a short time.',
          'We do not use cookies, ads, tracking or analytics tools. Your browser stores locally the language, the selected region, whether the sidebar is collapsed, your recent searches (you can remove them with "Clear recent") and a copy of the names and image references of champions, items, spells and runes from Data Dragon. During your visit it also keeps the scroll position of each page in session storage. That data is never sent to us.',
        ],
      },
      {
        titulo: 'Why we use it',
        parrafos: [
          'Only to show the match history, match details, play style analysis, leaderboard and champion statistics on this site. We do not sell or share data or use it for advertising. For each player we show only what is described above, built from Riot API data: we do not combine it with data from other sources.',
          'This is data Riot publishes through its API. We process it based on our legitimate interest in providing game statistics (Article 6(1)(f) GDPR) and as data obtained from publicly accessible sources (Argentine Personal Data Protection Law 25,326).',
        ],
      },
      {
        titulo: 'Service providers',
        parrafos: ['We rely on these providers, which process data outside Argentina, mainly in the United States:'],
        lista: [
          'Riot Games: source of the game data. Your browser loads the names and images of champions, items, spells, runes, abilities and summoner profile icons from its Data Dragon service: Riot receives your IP address when serving them, but not the address of the page you are viewing.',
          'Render: hosting for the site and the server, in the United States.',
          'Neon: database.',
        ],
      },
      {
        titulo: 'How long we keep it',
        parrafos: [
          'There is no fixed period: we keep profiles, their rank history and matches for as long as the service uses them to show statistics, like other game statistics sites. We delete them when the owner asks, or when Riot Games tells us a player has requested deletion of their data.',
          'On the leaderboard, tier, LP and wins and losses are replaced on every update. The Riot ID, icon, PUUID and most played roles and champions (recalculated periodically) of leaderboard players follow the same rule as profiles: no fixed period, and we delete them when the owner asks or when Riot Games notifies us of a deletion request.',
          'Matches analyzed for champion statistics have no fixed period either. There is a cap on how many we keep: once reached, we stop adding new matches.',
        ],
      },
      {
        titulo: 'Your rights and how to delete a profile',
        parrafos: [
          'You can ask to access, correct or delete your data, or object to its processing, by writing to {email} with your Riot ID and region. We may ask for proof that the account is yours. We reply within the legal deadlines.',
          'Deleting a profile removes its record, its rank history and the stored matches it took part in, with their items, runes and statistics. Since that data is public in the Riot API, it may be stored again if someone searches for that profile or if matches of other players it also took part in are imported. We cannot prevent that for now; if it happens, you can ask for deletion again.',
          'If you appear on the leaderboard, you can ask us to exclude you or correct your data by writing to {email} with your Riot ID and region. Since the leaderboard is built from public Riot data, you may appear again in a later update while you remain in those tiers; if that happens, you can ask again.',
          'For matches analyzed for champion statistics we do not store your Riot ID or PUUID: when you ask for deletion, we request the list of your matches from Riot and delete the ones we hold. So deletion covers the matches Riot still returns. Since they are public in the Riot API, a match we delete may be stored again if you or another leaderboard participant have it among your latest matches; if that happens, you can ask for deletion again.',
          "Argentina's Agency for Access to Public Information, as the supervisory authority under Law 25,326, handles complaints from anyone whose rights are affected by a breach of personal data protection rules.",
        ],
      },
      {
        titulo: 'Children',
        parrafos: [
          'The site is not aimed at children and we do not ask them for data. The game data we show is what Riot publishes for any account.',
        ],
      },
      {
        titulo: 'Changes',
        parrafos: ['If we change this policy, we publish the new version on this page and update the date above.'],
      },
    ],
  },
  terminos: {
    titulo: 'Terms of use',
    actualizado: 'Last updated: December 6, 2026',
    secciones: [
      {
        titulo: 'Using the site',
        parrafos: ['GenLoL is free and provided as is, with no guarantee of availability or accuracy. By using it you accept these terms.'],
      },
      {
        titulo: 'Data and analysis',
        parrafos: [
          'Data comes from the Riot Games API and may be delayed, wrong or incomplete. Ratings, ranks and play style traits are our own estimates for analyzing the game, not official evaluations or judgments about people.',
        ],
      },
      {
        titulo: 'Acceptable use',
        parrafos: ['You may not:'],
        lista: [
          'Make automated or bulk requests, or try to get around usage limits.',
          'Use the site to harass, single out or harm other players.',
          'Try to access non-public parts of the service or disrupt it.',
        ],
      },
      {
        titulo: 'Riot Games',
        parrafos: [
          "GenLoL isn't endorsed by Riot Games and doesn't reflect the views or opinions of Riot Games or anyone officially involved in producing or managing Riot Games properties. Riot Games, and all associated properties are trademarks or registered trademarks of Riot Games, Inc.",
        ],
      },
      {
        titulo: 'Liability',
        parrafos: [
          'To the extent permitted by law, we are not liable for damages arising from using or being unable to use the site. We may change or discontinue the service at any time.',
        ],
      },
      {
        titulo: 'Governing law and contact',
        parrafos: [
          'These terms are governed by the laws of the Argentine Republic. Questions: {email}. Data processing is explained in the privacy policy.',
        ],
      },
    ],
  },
}

export const DOCUMENTOS: Record<Idioma, Documentos> = { es, en }
