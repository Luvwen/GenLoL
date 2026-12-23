# API REST de lectura (KAN-20)

Solo lectura y sin login. El contrato completo se publica en `/v3/api-docs` (OpenAPI), pero solo si
`OPENAPI_ENABLED=true`: en prod queda apagado. Los tests lo prenden y verifican que esté.

| Método y ruta | Qué devuelve |
| --- | --- |
| `GET /perfiles/{region}/{Nombre-TAG}` | El Perfil y la primera página de su historial. Si el Perfil no está guardado, lo importa (KAN-13). Si ya está, no consulta a Riot. |
| `GET /perfiles/{region}/{Nombre-TAG}/partidas?pagina=0&tamano=20&cola=&campeon=&rol=` | El historial paginado de un Perfil ya guardado, de la Partida más nueva a la más vieja, con filtros opcionales y combinables (KAN-46). `tamano` va de 1 a 20 y `pagina` de 0 a 500. |
| `GET /partidas/{idDeRiot}` | El detalle de una Partida: los dos equipos con resultado, kills y objetivos, y los Participantes ordenados por Puesto, con Nota, Desglose, rasgos de estilo, equipamiento y duo (KAN-47). |
| `GET /partidas/{idDeRiot}/rangos` | Rango Solo/Duo de los Participantes de una Partida guardada, bajo demanda (KAN-79). |
| `GET /perfiles/{region}/{Nombre-TAG}/personajes/{campeonId}/rasgos` | Fortalezas y Puntos débiles del jugador con un personaje (KAN-32). No importa: un Perfil no guardado da 404. |
| `GET /perfiles/{region}/{Nombre-TAG}/resumen?cola=420` | Campeones más jugados y "jugaste con" de la temporada en curso (KAN-40). Sin `cola`, todas. No importa: un Perfil no guardado da 404. |
| `GET /perfiles/{region}/{Nombre-TAG}/lp?cola=420&dias=30` | Serie de LP de Solo/Duo (420, por defecto) o Flex (440) en los últimos `dias` (solo 1, 7 o 30; por defecto 30), de la más vieja a la más nueva (KAN-40). No importa. |
| `GET /campeones/{id}/estadisticas?rol=&tier=&region=` | Partidas, victorias, winrate y posiciones jugadas de un campeón, con sus runas, hechizos y Prioridad de habilidades más jugados (KAN-107) y sus ítems (KAN-108), sobre las Partidas guardadas (KAN-106) y la Muestra Apex (KAN-111). Los números salen de la base, sin esperar a la API de Riot; la primera respuesta puede esperar a Data Dragon unos 5 segundos. |
| `POST /perfiles/{region}/{Nombre-TAG}/actualizar` | La Actualización a demanda (KAN-14). |

## Reglas

- **Notas**: siempre se leen con la versión de lectura de la Fórmula (KAN-19), así nunca se mezclan dos versiones.
- **Historial**: cada Partida trae Nota y Puesto, sin Desglose (está en el detalle). Desde KAN-46 suma:
  - `items` (siempre 7 slots: 0-5 ítems, 6 baratija; null = vacío), `hechizo1`, `hechizo2`, `runaPrincipal`, `estiloSecundario` y `nivelCampeon`. Son ids de Data Dragon. En Partidas guardadas antes de KAN-45 vienen todos en null.
  - `csPorMinuto` (un decimal; null sin duración), `kp` (participación en kills, 0 a 100, un decimal; null si el equipo no hizo kills) y `dano` (daño a campeones).
  - `participantes`: los jugadores de la Partida por equipo, en el orden de Riot. Cada uno trae `campeonId`, `equipo`, `nombre`, `etiqueta` y `duo`. Sin PUUID ni rango.
  - `duo` es true si ese jugador tiene en su equipo de esa Partida a alguien con quien jugó, en el mismo equipo, 2 o más Partidas guardadas. Se calcula al leer, solo para los jugadores de la página.
- **Detalle de Partida** (KAN-47):
  - `equipos`: uno por equipo, en orden (100, 200). Cada uno trae `equipo`, `gano` y `asesinatos` (salen de sus Participantes) y los objetivos `torres`, `inhibidores`, `dragones`, `heraldos` y `barones`. Los objetivos vienen en null en Partidas guardadas antes de KAN-45 o si Riot no los mandó.
  - Cada Participante suma `items` (7 slots, null = vacío), `hechizo1`, `hechizo2`, `runaPrincipal`, `estiloSecundario`, `nivelCampeon` y `duo`, con la misma regla que el historial. En Partidas viejas, el equipamiento viene en null.
  - Cada Participante suma `build` (KAN-69), o null si no hay ningún dato. Trae:
    - `estiloPrincipal`, `runasPrincipales` (la primera es la runa clave), `runasSecundarias` y `fragmentos` (ofensivo, flexible y defensivo). Son ids; los de fragmentos no están en `runesReforged.json` de Data Dragon.
    - `compras`: compras y ventas en orden, cada una con `segundo` de la Partida, `itemId` y `venta`. Lo que el jugador deshizo no aparece.
    - `habilidades`: una por nivel, en orden: 1 = Q, 2 = W, 3 = E, 4 = R. Sin evoluciones.
    - Cada campo es null si falta el dato (Partida vieja o Riot no mandó la cronología). Una lista vacía significa que no hubo.
  - Los rasgos se calculan para los 10 Participantes, solo con datos de la Partida y la media de su personaje y Rol: sin PUUID y sin historial cruzado. El rango no viene en el detalle: se pide aparte (ver "Rangos de la Partida").
  - Para la pestaña Equipos (KAN-79), cada equipo suma `oro` (la suma del oro de sus Participantes) y cada Participante suma `danoRecibido`, `centinelasColocadas`, `centinelasDestruidas`, `centinelasControl` y `nivelInvocador` (el de esa Partida), más `posicion` (0 a 9, clave para cruzar con `/rangos`). Los cinco primeros vienen en null en Partidas guardadas antes de V19 o si Riot no los mandó; no se inventan ceros. K/D/A y CS por minuto se calculan en el frontend con los datos que ya trae.
  - Un id con formato inválido da 400. Un id válido que no existe da 404 `PARTIDA_NO_ENCONTRADA`.
- **Rangos de la Partida** (KAN-79): `GET /partidas/{idDeRiot}/rangos` devuelve una lista con un elemento por Participante, en orden de `posicion`: `posicion` (0 a 9, el orden del Participante en la Partida por id guardado; clave estable, no sensible y única, la misma que trae cada Participante del detalle y con la que se cruzan los dos endpoints), `nombre` y `etiqueta` (informativos: pueden venir vacíos en Partidas viejas), `tier`, `division` y `lp` de Solo/Duo, y `nivelInvocador` (el guardado de esa Partida).
  - **Reemplaza la decisión "sin rango de terceros" de KAN-44 y KAN-37**: ahora el rango de los otros Participantes se consulta a League-v4, pero solo bajo demanda y con los cuidados de abajo.
  - Los PUUID se leen de la base a partir del id de la Partida guardada; nunca vienen del cliente. Un id inválido da 400 y uno que no existe, 404 `PARTIDA_NO_ENCONTRADA`.
  - `tier`, `division` y `lp` son null si el jugador no tiene rango Solo/Duo, si Riot falló o no hubo cupo. `division` es null también de Maestro para arriba. Un fallo parcial nunca da 500.
  - **Caché**: primero el último registro de `rango_registro` de Solo/Duo si tiene menos de 1 hora; después una caché en memoria por PUUID (1 hora, máximo 5000 entradas con evicción de la más vieja; los errores, 1 minuto); recién entonces Riot. Una sola llamada por PUUID a la vez.
  - **Menor prioridad que las búsquedas**: la llamada no espera ni reintenta. Si el límite de tasa de la plataforma no tiene cupo inmediato (se deja libre el 30 % para las búsquedas) o el circuito de las búsquedas no está cerrado (abierto o semiabierto), ese rango queda null. Estas consultas nunca informan al circuito: ningún error de terceros (5xx, red, 429) lo abre, y no toman su llamada de prueba. Un 429 frena el host por su `Retry-After`.
  - Lo obtenido se registra en `rango_registro` con la misma deduplicación que las búsquedas.
  - **Límite por IP propio**: 5 por minuto (`genlol.limites.rangos`), aparte del general, porque un pedido puede hacer hasta 10 llamadas a Riot.
  - Respuesta `Cache-Control: no-store`.
- **Filtros del historial** (KAN-46): `cola` (400, 420, 440, 450 o 490), `campeon` (entero positivo) y `rol` (`TOP`, `JUNGLE`, `MIDDLE`, `BOTTOM` o `UTILITY`). Sin filtros, todas. Un valor inválido da 400. Sin resultados, `items` vacío y `hayMas` false.
- **Paginación del historial**: por número de página (offset acotado), `hayMas` indica si hay otra. El scroll infinito de la web (KAN-48) pide `pagina + 1` al llegar al final y descarta repetidas por `id`. Son 4 consultas fijas por página, sin N+1.
- **`estado`** de cada Participante:
  - `EVALUADA`: tiene Nota y Puesto.
  - `ABANDONO`: sin Nota y último.
  - `REMAKE`: la Partida terminó por Remake.
  - `COLA_NO_EVALUABLE`: por ejemplo ARAM.
  - `PENDIENTE`: le falta la Nota en la versión de lectura.
- **`marcada`**: la Partida es evaluable y tiene al menos un Abandono.
- **`rasgos`** de cada Participante en el detalle (KAN-31): sus Fortalezas y Puntos débiles frente a la media de su personaje y Rol. Son descriptivos y no tocan la Nota.
  - `estado` vale `CLASIFICADO` si al menos un rasgo se pudo comparar; las listas pueden venir vacías si ninguno se aleja ±30 % de la media. Vale `SIN_DATOS` si no hay con qué comparar: cola no evaluable, Remake, Abandono, sin Rol, sin valores o media con menos de 10 Partidas.
  - `fortalezas` y `puntosDebiles` tienen hasta 3 elementos cada una. Cada elemento trae `rasgo`, `valor`, `media`, `diferenciaPorcentual` y `muestra` (cuántas Partidas forman la media).
  - `diferenciaPorcentual` viene orientada: positiva es mejor. En `MUERTES` ("muere poco"), −92 se lee "muere un 92 % más que la media".
  - Se calculan con dos consultas por Partida, sin importar cuántos Participantes tenga.
- **Rasgos por personaje** (KAN-32, KAN-86): se miran todas las Partidas del jugador con ese personaje
  en la temporada en curso, solo de Solo/Duo (420) y Flex (440), sin Remake ni Abandono, con Rol y
  con algún valor de rasgo. Sin tope de cantidad ni elección de Rol: entran los Roles que haya
  jugado. Sin temporada vigente, ninguna Partida. Cada Partida se compara contra la media de su
  propio personaje y Rol: por rasgo, ratio = valor / media; se promedian los ratios y el promedio se
  compara contra 1 con el mismo umbral (±30 %), tope (3 por lado) y sentido que en el detalle. La
  media se acepta con cualquier cantidad de Partidas (al menos 1). Una media en 0 o por debajo de la
  mínima del rasgo no aporta a ese rasgo. Solo el estado actual, sin evolución.
  - `estado` vale `OK` (con `rol`, `partidasUsadas` y las listas, que pueden venir vacías) o `DATOS_INSUFICIENTES` (ninguna Partida de Solo/Duo o Flex con el personaje en la temporada, o ninguna con media comparable). Una sola Partida alcanza.
  - `partidasUsadas` son las Partidas consideradas. `rol` es el Rol si todas son del mismo y null si son de Roles distintos. En cada rasgo, `valor` y `media` son los promedios de las Partidas que aportaron y `muestra` cuántas fueron.
  - Con `DATOS_INSUFICIENTES` la respuesta tiene siempre la misma forma: `rol` null, `partidasUsadas` 0 y listas vacías.
  - `campeonId` es el id numérico de Riot (1 a 99999); otro valor da 400.
- **Perfil: ícono, nivel y rango** (KAN-39):
  - `iconoId` y `nivel` son los de Summoner-v4, consultado al buscar o actualizar (como máximo cada 10 minutos, KAN-56). Valen null si Riot todavía no los devolvió.
  - `rangos`: el rango actual por cola. Cada elemento trae `cola`, `tier`, `division`, `lp`, `victorias`, `derrotas` y `registradoEn`.
    - Es el último registro dentro de la temporada en curso; sin registros en ella, la lista viene vacía.
    - `division` es null de Maestro para arriba.
    - Se registra con League-v4 en cada búsqueda que importa el Perfil y en cada Actualización, y solo para el Perfil buscado. Leer el Perfil después no consulta a Riot.
    - Si League-v4 falla, la búsqueda sigue y queda el último rango registrado.
  - `temporadas`: el rango final de cada temporada terminada en la que hay registros del Perfil, por cola. Es el último registro antes del fin de la temporada y se calcula al leer. Van de la temporada más nueva a la más vieja.
- **Forma reciente** (`forma` en el Perfil, KAN-40): las últimas 20 Partidas evaluables con Nota (Solo/Duo, Flex o Normal Draft, sin Remakes ni Abandonos del jugador). Trae `partidas`, `victorias`, `winrate` (0 a 100), `notaPromedio` y `puestoPromedio`. Sin ninguna, `partidas` es 0 y los promedios vienen en null.
- **Resumen** (KAN-40):
  - Usa solo las Partidas de la temporada en curso, sin Remakes. Sin temporada vigente, las listas vienen vacías.
  - `cola` es una lista cerrada: 400, 420, 440, 450 o 490. Cualquier otro valor da 400.
  - `campeones`: hasta 20, ordenados por partidas. Cada uno trae `campeonId`, `partidas`, `victorias`, `winrate`, `kda` ((K + A) / max(M, 1)), `notaPromedio` (null si ninguna tiene Nota, como en ARAM) y, desde KAN-57, los promedios por Partida `asesinatosPromedio`, `muertesPromedio`, `asistenciasPromedio` y `csPromedio` (un decimal), y `csPorMinuto` (CS total sobre la duración total, un decimal; null si la duración suma 0).
  - `jugasteCon`: quienes jugaron en el mismo equipo al menos 2 Partidas, hasta 10. Solo `nombre` y `etiqueta`, más `partidas`, `victorias` y `winrate`.
- **Serie de LP** (KAN-40): cada punto trae `fecha`, `tier`, `division` y `lp`, tal como se registraron (ver Perfil). `cola` solo acepta 420 o 440, y `dias` solo acepta 1, 7 o 30 (KAN-77); cualquier otro valor da 400, sin ajuste silencioso. Sin registros, `[]`.
- **Estadísticas de campeón** (KAN-106, [ADR 0007](adr/0007-estadisticas-de-campeones.md)):
  - `{id}` es el id numérico del campeón (`[1-9][0-9]{0,5}`). `rol` (`TOP`, `JUNGLE`, `MIDDLE`, `BOTTOM` o `UTILITY`), `tier` (`IRON` a `CHALLENGER`) y `region` (código de plataforma: `la2`, `euw1`...) son opcionales, combinables y sin distinguir mayúsculas; ausentes o vacíos significan todos. Un valor inválido da 400 `PARAMETRO_INVALIDO` con un mensaje fijo.
  - Solo cuentan las Partidas de Ranked Solo/Duo (420) sin Remakes y con Rol, de todos los parches. Los Abandonos cuentan. El tier es el del Participante en esa Partida, con la regla de los benchmarks (KAN-81).
  - Suma dos fuentes: las Partidas guardadas y la Muestra Apex ([ADR 0008](adr/0008-muestra-apex.md)), cuyo tier es el del snapshot Solo/Duo al capturarla. Una Partida que está en las dos cuenta una vez, con los datos de la guardada.
  - Respuesta: `campeonId`, `rol` (el aplicado: el pedido o el más jugado con esos `tier` y `region`; en empate, el primero en el orden TOP, JUNGLE, MIDDLE, BOTTOM, UTILITY; null sin Partidas), `tier` (null = todos), `region` (en minúscula; null = todas), `partidas`, `victorias` y `winrate` (0 a 100, un decimal; null con 0 Partidas) del Rol aplicado, `partidasMuestra` (cuántas de esas `partidas` vienen de la Muestra Apex), el pick rate y el ban rate (KAN-114, ver abajo), `categoria` (KAN-115), `posiciones` (siempre los 5 Roles en ese orden, cada uno con `rol` y `partidas`) y los bloques `runas`, `hechizos`, `habilidades` (KAN-107) e `items` (KAN-108), sobre las Partidas del Rol aplicado y con los mismos filtros y exclusiones:

    ```json
    {
      "campeonId": 103, "rol": "MIDDLE", "tier": null, "region": "la2",
      "partidas": 40, "victorias": 22, "winrate": 55.0, "partidasMuestra": 25,
      "pickRate": 8.0, "basePickRate": 500,
      "banRate": 12.5, "partidasConBaneo": 25, "partidasConDatoDeBaneos": 200, "motivoSinBanRate": null,
      "categoria": {"letra": "A", "puntaje": 71.3, "campeonesComparados": 24, "usaBanRate": true, "motivo": null},
      "posiciones": [{"rol": "TOP", "partidas": 2}, {"rol": "JUNGLE", "partidas": 0}, {"rol": "MIDDLE", "partidas": 40},
                     {"rol": "BOTTOM", "partidas": 0}, {"rol": "UTILITY", "partidas": 0}],
      "runas": {"partidas": 18, "victorias": 11, "winrate": 61.1, "partidasConDato": 37,
                "estiloPrincipal": 8100, "principales": [8112, 8139, 8138, 8106],
                "estiloSecundario": 8200, "secundarias": [8210, 8226], "fragmentos": [5008, 5008, 5001]},
      "hechizos": {"partidas": 31, "victorias": 17, "winrate": 54.8, "partidasConDato": 40,
                   "hechizo1": 4, "hechizo2": 14},
      "habilidades": {"partidas": 24, "victorias": 14, "winrate": 58.3, "partidasConDato": 30,
                      "prioridad": [1, 3, 2],
                      "niveles": [1, 3, 2, 1, 1, 4, 1, 3, 1, 3, 4, 3, 3, 2, 2, 4, 2, null]},
      "items": {
        "iniciales": {"partidas": 20, "victorias": 12, "winrate": 60.0, "partidasConDato": 36,
                      "items": [1056, 2003, 2003]},
        "completosDisponibles": true,
        "cores": {"partidasConDato": 30, "opciones": [
          {"items": [6655, 3020, 4645], "partidas": 7, "victorias": 5, "winrate": 71.4},
          {"items": [6655, 4645, 3020], "partidas": 4, "victorias": 2, "winrate": 50.0},
          {"items": [6655, 3020, 3157], "partidas": 3, "victorias": 1, "winrate": 33.3}
        ]},
        "opciones": [
          {"posicion": 4, "partidasConDato": 19, "items": [{"item": 3089, "partidas": 8, "victorias": 5, "winrate": 62.5}]},
          {"posicion": 5, "partidasConDato": 9, "items": [{"item": 3135, "partidas": 4, "victorias": 2, "winrate": 50.0}]},
          {"posicion": 6, "partidasConDato": 0, "items": []}
        ],
        "caminos": [
          {"item": 6655, "partidas": 12, "partidasConDato": 34, "componentes": [3145, 1052, 3802]},
          {"item": 3020, "partidas": 21, "partidasConDato": 35, "componentes": [1001]},
          {"item": 4645, "partidas": 9, "partidasConDato": 18, "componentes": []},
          {"item": 3157, "partidas": 5, "partidasConDato": 11, "componentes": [3191]}
        ]
      }
    }
    ```

  - **Pick rate y ban rate** (KAN-114), de 0 a 100 con un decimal, sobre todas las Partidas de Solo/Duo sin Remakes de las dos fuentes (cada una, una vez) y con el filtro de `region`:
    - `pickRate`: Partidas del campeón en el Rol aplicado sobre `basePickRate`, el total de Partidas. 0.0 si no se jugó; null con base 0.
    - Con filtro de `tier`, `basePickRate` son las participaciones con ese tier (también las que no tienen Rol) y `pickRate`, las del campeón en el Rol aplicado sobre la décima parte de la base: así la escala es la misma que sin filtro. Con muy pocas participaciones la cuenta puede pasar de 100 y se limita a 100.0; `basePickRate` dice de qué tamaño es la muestra.
    - `banRate`: `partidasConBaneo` (Partidas con el campeón baneado; si lo banearon los dos equipos cuenta una vez) sobre `partidasConDatoDeBaneos`, las Partidas de las que se saben los baneos. No depende del Rol. 0.0 si hay dato y nunca se baneó.
    - Los baneos se guardan desde KAN-114: las Partidas anteriores no tienen dato y no entran en la base. Sin ninguna con dato, `banRate` es null, las dos cantidades 0 y `motivoSinBanRate` es `SIN_DATOS`. Con filtro de `tier` los tres son null y el motivo es `FILTRO_DE_RANGO`: los baneos son de la Partida, no de un Participante. En los demás casos el motivo es null.
    - Salen de un agregado común a todos los campeones, por `tier` y `region`, que se guarda en memoria 10 minutos aparte del resto: `partidas` puede diferir en ese rato de `pickRate` y de `categoria`.
    - Si ese agregado falla o alguna de sus consultas supera los 2 segundos, la respuesta es 200 igual: todos los campos de este punto son null con `motivoSinBanRate` en `NO_DISPONIBLE`.
  - **`categoria`** (KAN-115, [ADR 0009](adr/0009-categoria-de-campeon.md)): compara al campeón con los que tienen 20 Partidas o más en el Rol aplicado, con los mismos filtros. `letra` es `S`, `A`, `B`, `C` o `D` y `puntaje` va de 0 a 100 con un decimal. `campeonesComparados` cuenta a los que llegan a ese mínimo, incluido él. `usaBanRate` es false con filtro de `tier` o con menos de 100 Partidas con dato de baneos. Sin categoría, `letra` y `puntaje` son null y `motivo` es `MUESTRA_INSUFICIENTE` (menos de 20 Partidas del campeón), `POCOS_COMPARABLES` (menos de 10) o `NO_DISPONIBLE` (falló el agregado; `campeonesComparados` es null).
  - En cada bloque, `partidas`, `victorias` y `winrate` son los de la opción más jugada (la que se muestra) y `partidasConDato`, las Partidas con el dato completo de ese bloque. Sin ninguna, el bloque viene con `partidas`, `victorias` y `partidasConDato` en 0, y `winrate` y todo su contenido en null.
  - `runas` es la página como una unidad. Está completa con los dos estilos, 4 `principales`, 2 `secundarias` y 3 `fragmentos`. `principales` y `fragmentos` van en su orden; `secundarias`, de menor a mayor (su orden no distingue páginas).
  - `hechizos` es el par sin importar la tecla: `hechizo1` es el de id menor. Está completo con los dos.
  - `habilidades`: 1 = Q, 2 = W, 3 = E, 4 = R. `prioridad` son Q, W y E en el orden en que llegaron a 5 puntos; se determina si al menos dos llegaron (la tercera se deduce) y, si no, la Partida no cuenta en este bloque. `niveles` tiene 18 posiciones (posición = nivel), cada una con la habilidad más elegida en ese nivel entre las Partidas con la `prioridad` mostrada; null donde ninguna llegó.
  - `items` (KAN-108) sale de las compras y ventas de cada Partida, con los "deshacer" ya aplicados, ordenadas por segundo (a igual segundo, en el orden guardado). Una Partida sin eventos no cuenta en ninguna de sus partes.
    - `iniciales`: lo comprado hasta el segundo 90 inclusive, menos lo vendido hasta ese segundo (cada venta saca una compra anterior de ese ítem; las ventas posteriores no importan). Se conservan los repetidos, va ordenado por id y no incluye las baratijas (3340, 3363 y 3364). Si no queda nada, la Partida no cuenta en iniciales.
    - Ítem completo, según el `item.json` de Data Dragon: está en el mapa 11, tiene componentes (`from`), no tiene las etiquetas `Consumable` ni `Trinket`, no es una mejora del ítem inicial de apoyo (`GoldPer` en él y en alguno de sus componentes) y, además, no se convierte en nada comprable (`into` vacío, o solo transformaciones) o es una bota mejorada (`Boots`). No lo es si viene, directa o indirectamente, de otro ítem completo: las botas de nivel 3 no ocupan otra posición. Puede ser completo un ítem que hoy no se compra, por las Partidas de parches viejos.
    - Cada ítem completo cuenta una vez por Partida, en su primera compra, aunque después se venda o se recompre. Un ítem que no está en el catálogo vigente se saltea sin error, así que en esa Partida los siguientes corren una posición.
    - `cores`: un core son los 3 primeros completos, en orden de compra; los mismos ítems en otro orden son otro core. Con menos de 3 la Partida no cuenta. `opciones` son los 3 más jugados (o menos), del más jugado al menos, cada uno con sus `items`, `partidas`, `victorias` y `winrate`. `partidasConDato` son todas las Partidas con core, así que la suma puede ser menor (KAN-117; antes, `core` con uno solo).
    - `opciones`: posiciones 4, 5 y 6, sobre todas las Partidas que llegaron a esa posición (no solo las de los cores mostrados, porque la muestra es chica). `partidasConDato` son esas Partidas, e `items`, los 3 más jugados (o menos) sin los del core más jugado, con sus `partidas`, `victorias` y `winrate`. Por eso la suma puede ser menor que `partidasConDato`.
    - `caminos` (KAN-118): por cada ítem distinto de los cores mostrados (hasta 9, en el orden en que aparecen), en qué orden se compran sus componentes. `componentes` es el orden más jugado, con repetidos y con los componentes de los componentes; vacío significa que se compra de una vez. `partidas` son las que siguieron ese orden y `partidasConDato`, todas las que completaron el ítem, hayan llegado o no a un core.
      - No se guarda qué componente usó cada ítem, así que se infiere. Los ítems completos se procesan en el orden de su primera compra y cada uno toma, de lo comprado antes, lo que pide su receta y no se vendió ni quedó en un ítem anterior. Si se compró un componente intermedio, una copia posterior de sus partes ya no se cuenta para ese ítem. De varias copias, una venta saca la última.
      - La receta es la del catálogo vigente, no la del parche de cada Partida (ADR 0007). Un ítem con una receta anómala (un ciclo, más de 8 niveles o más de 64 componentes) no aparece en `caminos`.
    - **No disponible contra sin Partidas**: sin catálogo, `completosDisponibles` es false y `cores`, `opciones` y `caminos` vienen en null (los `iniciales` se calculan igual). Con catálogo y sin Partidas, `completosDisponibles` es true, `cores` viene con `partidasConDato` 0 y `opciones` vacío, `caminos` vacío, y las 3 posiciones con `partidasConDato` 0 e `items` vacío.
    - **Catálogo**: se descarga de Data Dragon (`es_MX`, última versión) con el primer pedido y queda en memoria 24 horas (`genlol.campeones.items`). Sin copia, la respuesta puede esperar esa descarga unos 5 segundos; con una copia vencida se usa la anterior y se refresca en segundo plano. Después de un fallo no se reintenta durante 60 segundos. Una respuesta con `completosDisponibles` en false no se guarda en la caché.
  - Empates, en los bloques, en cada nivel y en cada posición de `opciones`: más partidas, después más victorias y después los ids menores, comparados en orden lexicográfico (runas: `estiloPrincipal`, `principales`, `estiloSecundario`, `secundarias`, `fragmentos`; hechizos: `hechizo1`, `hechizo2`; habilidades: `prioridad`; nivel: la habilidad; iniciales, cores, opciones y caminos: los ítems en el orden mostrado).
  - Una Partida guardada sin build cuenta para `hechizos` pero no para `runas` ni `habilidades`, aunque esté también en la Muestra Apex. Un build incompleto no da error: no cuenta en su bloque.
  - Un campeón o una combinación sin Partidas responde 200 con ceros. No se exponen PUUID, Riot ID ni ids de Perfil o Partida.
  - Se calcula al leer y se guarda en memoria 10 minutos: una Partida recién importada puede tardar ese rato en verse.
  - Un pedido con filtros válidos puede disparar en segundo plano el ciclo del Resumen Apex, que alimenta la muestra: como mucho un intento cada 10 segundos por instancia y un ciclo por minuto en total. No cambia la respuesta ni su tiempo.
  - **Límite por IP propio**: 30 por minuto (`genlol.limites.campeones`; cuentan GET y HEAD), además del general.
  - Respuesta `Cache-Control: no-store`.
- **Límite por IP**: `/resumen`, `/lp` y `/partidas` cuentan como los rasgos por personaje (límite general y control de enumeración de Perfiles).
- **Datos expuestos**: no se exponen PUUID ni ids internos. Las Partidas se identifican por su id de Riot.
- **Caché**: todas las respuestas llevan `Cache-Control: no-store`.

## Errores

Todos los errores salen como `application/problem+json` con un `codigo` estable. El `detail` es texto para mostrar y puede cambiar.

| Estado | `codigo` |
| --- | --- |
| 400 | `PARAMETRO_INVALIDO` |
| 404 | `PERFIL_NO_ENCONTRADO`, `PARTIDA_NO_ENCONTRADA` |
| 429 | `EN_ESPERA` (cooldown o tope global, con `Retry-After`) |
| 429 | `LIMITE_EXCEDIDO` (límite por IP, con `Retry-After`) |
| 502 | `RIOT_NO_DISPONIBLE` |
| 503 | `SERVICIO_OCUPADO` |
| 500 | `ERROR_INTERNO` |

Los errores propios de Spring MVC también traen `codigo`:
- 400: `PARAMETRO_INVALIDO`.
- 404 de ruta: `RECURSO_NO_ENCONTRADO`.
- 405: `METODO_NO_PERMITIDO`.

## Límites conocidos

- **Región**: la región de un Perfil la fija su primera importación. Si después se lo busca con otra
  región, se devuelve el mismo Perfil con su región real y no se lo muda: la región que manda el
  cliente no prueba nada, porque Account-v1 es global. Las transferencias de cuenta entre regiones
  todavía no se detectan.
- **Renombres**: si un Perfil guardado se renombra y otro jugador toma su Riot ID viejo, buscar ese
  Riot ID muestra el Perfil viejo, porque un Perfil ya guardado no se consulta a Riot. Se corrige
  cuando el dueño original lo busca con su nombre nuevo.

## Límites por IP (KAN-25)

Por IP y por minuto: 60 peticiones a la API pública, 15 búsquedas de Perfil (pueden importar), 5
consultas de rangos de una Partida (KAN-79, llaman a Riot), 30 de estadísticas de campeón (KAN-106) y 5 Actualizaciones. Más de 30 Riot IDs distintos en 10 minutos bloquean la IP 10 minutos (enumeración);
los rasgos por personaje, el resumen, la serie de LP y el historial también cuentan para ese tope. Al pasarse: 429 `LIMITE_EXCEDIDO` con
`Retry-After`. `/health` no cuenta. La cuota de Riot la siguen protegiendo además el tope de
importaciones simultáneas y el tope global de Actualizaciones. Detalle en
[observabilidad.md](observabilidad.md).