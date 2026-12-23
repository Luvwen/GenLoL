# Observabilidad y límites de abuso (KAN-25)

## Límites por IP

- **Niveles** (por IP, ventanas fijas de 1 minuto, `genlol.limites` en `application.yml`):
  - API pública (`/perfiles/**`, `/partidas/**`): 60.
  - Búsqueda (`GET /perfiles/{region}/{riotId}`, puede importar desde Riot): 15.
  - Rangos de una Partida (`GET /partidas/{id}/rangos`, llama a Riot hasta 10 veces, KAN-79): 5. Métrica de rechazos con `nivel=rangos`.
  - Leaderboard Apex (`GET /leaderboard`, KAN-91, no llama a Riot; frena el scraping): 20. Métrica de rechazos con `nivel=leaderboard`.
  - Estadísticas de campeón (`GET` y `HEAD /campeones/{id}/estadisticas`, KAN-106; cada combinación nueva de filtros agrega en la base y, desde KAN-111, puede disparar el ciclo de la Muestra Apex): 30. Métrica de rechazos con `nivel=campeones`.
  - Actualización (`POST .../actualizar`): 5.
  - Enumeración: más de 30 Riot IDs distintos en 10 minutos bloquean la IP 10 minutos, para toda la API.
- **Respuesta**: 429 `application/problem+json` con `codigo: LIMITE_EXCEDIDO` y `Retry-After`. Lleva las
  cabeceras CORS para que el frontend pueda leerla.
- **IP real**: `PROXY_SALTOS` dice cuántos proxies confiables agregan su entrada a `X-Forwarded-For`.
  El cliente es esa entrada contando desde la derecha; lo que el cliente mande a la izquierda se ignora,
  así no se puede falsificar. En Render vale 1. Render no documenta el formato: **verificar después
  de cada cambio de infraestructura** que dos clientes distintos no compartan límite. Si llegan
  peticiones sin esa entrada, se usa la IP de la conexión, sube `genlol.limites.ip_fallback` y sale
  un WARN (como mucho uno por minuto): es la señal de un `PROXY_SALTOS` mal puesto.
- **IPv6**: se limita por /64 (un cliente suele tener la /64 entera y podría rotar direcciones).
- **Ruta**: los filtros deciden sobre la ruta normalizada (decodificada, sin `;parámetros`), la misma
  que atiende Spring MVC: `/perfile%73/...` o `/metrics;x=1` no esquivan nada.
- **Memoria**: tope duro de 50.000 claves vigentes (`max-claves`); con el tope lleno, una IP nueva
  recibe 429. Las ventanas vencidas se purgan como mucho una vez por segundo.
- **Alcance**: en memoria, por instancia. Con una sola instancia (plan gratis) alcanza; con varias,
  cada una limita lo suyo y la cuota de Riot la siguen cuidando los topes globales.

## Logs

- **Correlación**: cada petición tiene un `requestId` (cabecera `X-Request-Id`; se respeta uno válido
  que mande el cliente). Va en el MDC: en texto plano aparece entre corchetes y en Render, con
  `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`, como campo del JSON.
- **Línea de acceso** (`genlol.acceso`): método, **plantilla** de la ruta (nunca la URL real, que lleva
  el Riot ID), estado, duración y un seudónimo de la IP. `/health` no se registra.
- **Sin PII**: no se registran Riot ID, PUUID, IP en claro, cuerpos ni cabeceras. El seudónimo es un
  HMAC con una clave aleatoria que vive en memoria: sirve para correlacionar dentro de un proceso,
  pero no se puede revertir ni cruzar entre reinicios. `RiotId.toString()` sale enmascarado. Un test
  de integración verifica que los logs de una petición no contengan esos datos.
- **Retención**: la de Render (plan gratis, pocos días). No se exportan a otro servicio.

## Métricas

`/metrics` (Actuator) solo con `Authorization: Bearer <METRICS_TOKEN>`; sin token, o con uno
incorrecto, responde el mismo 404 problem+json que una ruta inexistente.

| Métrica | Qué mide |
| --- | --- |
| `http.server.requests` | Latencia y estado por plantilla de ruta (errores 4xx/5xx) |
| `genlol.riot.solicitudes` | Uso de la cuota de Riot: cada intento, por `host` (cluster como `americas` o plataforma como `la2`, que usan League-v4 y Summoner-v4), `endpoint` (`cuenta`, `ids_partidas`, `partida`, `cronologia`, `cronologia_terceros` (Muestra Apex, KAN-111), `rangos`, `invocador`) y resultado (`2xx`, `404`, `429`, `5xx`, `otro`, `red`). La etiqueta `host` reemplaza a `cluster` desde KAN-39 |
| `genlol.actualizaciones` | Actualizaciones por resultado (`exito`, `en_espera`, `ocupado`, `fallo`) |
| `genlol.limites.rechazos` | Rechazos por límite, por nivel |
| `genlol.alertas` | Alertas disparadas, por tipo |
| `genlol.limites.ip_fallback` | Peticiones sin la entrada del proxy en X-Forwarded-For |
| `genlol.partidas.sin_items` | Partidas que se ven sin ítems en el Historial, sin contar Remakes ni las que Riot ya no tiene (KAN-60). Tiene que dar 0. Es un gauge que consulta la base, cacheado 5 minutos |

Ejemplo: `curl -H "Authorization: Bearer $METRICS_TOKEN" https://genlol-api-dev.onrender.com/metrics/genlol.riot.solicitudes`.

## Alertas

Cada 5 minutos (a demanda, con el tráfico: no hay jobs programados) se comparan los contadores con la
lectura anterior. Con 10 o más errores 5xx, o 5 o más Actualizaciones fallidas, se escribe una línea
`ALERTA <TIPO>` en nivel ERROR y suma `genlol.alertas`. `PARTIDAS_SIN_ITEMS` avisa cuando
`genlol.partidas.sin_items` es mayor que 0: la ingesta dejó de guardar el equipamiento o falta correr el
backfill (`docs/backfill-items.md`). Entre dos alertas del mismo tipo pasan al menos
30 minutos.

**Canal de aviso: pendiente de definir.** Hoy la alerta queda en los logs de Render y en la métrica.
