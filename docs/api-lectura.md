# API REST de lectura (KAN-20)

Solo lectura y sin login. El contrato completo se publica en `/v3/api-docs` (OpenAPI), pero solo si
`OPENAPI_ENABLED=true`: en prod queda apagado. Los tests lo prenden y verifican que esté.

| Método y ruta | Qué devuelve |
| --- | --- |
| `GET /perfiles/{region}/{Nombre-TAG}` | El Perfil y la primera página de su historial. Si el Perfil no está guardado, lo importa (KAN-13). Si ya está, no consulta a Riot. |
| `GET /perfiles/{region}/{Nombre-TAG}/partidas?pagina=0&tamano=20` | El historial paginado de un Perfil ya guardado, de la Partida más nueva a la más vieja. `tamano` va de 1 a 50. |
| `GET /partidas/{idDeRiot}` | El detalle de una Partida: los Participantes ordenados por Puesto, con Nota y Desglose. |
| `POST /perfiles/{region}/{Nombre-TAG}/actualizar` | La Actualización a demanda (KAN-14). |

## Reglas

- **Notas**: siempre se leen con la versión de lectura de la Fórmula (KAN-19), así nunca se mezclan dos versiones.
- **Historial**: cada Partida trae solo Nota y Puesto. El Desglose está en el detalle.
- **`estado`** de cada Participante:
  - `EVALUADA`: tiene Nota y Puesto.
  - `ABANDONO`: sin Nota y último.
  - `REMAKE`: la Partida terminó por Remake.
  - `COLA_NO_EVALUABLE`: por ejemplo ARAM.
  - `PENDIENTE`: le falta la Nota en la versión de lectura.
- **`marcada`**: la Partida es evaluable y tiene al menos un Abandono.
- **Datos expuestos**: no se exponen PUUID ni ids internos. Las Partidas se identifican por su id de Riot.
- **Caché**: todas las respuestas llevan `Cache-Control: no-store`.

## Errores

Todos los errores salen como `application/problem+json` con un `codigo` estable. El `detail` es texto para mostrar y puede cambiar.

| Estado | `codigo` |
| --- | --- |
| 400 | `PARAMETRO_INVALIDO` |
| 404 | `PERFIL_NO_ENCONTRADO`, `PARTIDA_NO_ENCONTRADA` |
| 429 | `EN_ESPERA` (con `Retry-After`) |
| 502 | `RIOT_NO_DISPONIBLE` |
| 503 | `SERVICIO_OCUPADO` |
| 500 | `ERROR_INTERNO` |

Los errores propios de Spring MVC (por ejemplo, un parámetro no numérico o un método no permitido) salen como problem+json, pero sin `codigo`.

El límite de peticiones por IP llega con KAN-25. Hasta entonces, la cuota de Riot la cuidan el tope de importaciones simultáneas y el tope global de Actualizaciones.
