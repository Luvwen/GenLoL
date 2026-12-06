# Observabilidad y límites de abuso (KAN-25)

## Límites por IP

- **Niveles** (por IP, ventanas fijas de 1 minuto, `genlol.limites` en `application.yml`):
  - API pública (`/perfiles/**`, `/partidas/**`): 60.
  - Búsqueda (`GET /perfiles/{region}/{riotId}`, puede importar desde Riot): 15.
  - Actualización (`POST .../actualizar`): 5.
  - Enumeración: más de 30 Riot IDs distintos en 10 minutos bloquean la IP 10 minutos, para toda la API.
- **Respuesta**: 429 `application/problem+json` con `codigo: LIMITE_EXCEDIDO` y `Retry-After`. Lleva las
  cabeceras CORS para que el frontend pueda leerla.
- **IP real**: `PROXY_SALTOS` dice cuántos proxies confiables agregan su entrada a `X-Forwarded-For`.
  El cliente es esa entrada contando desde la derecha; lo que el cliente mande a la izquierda se ignora,
  así no se puede falsificar. En Render vale 1. Render no documenta el formato: **verificar después
  de cada cambio de infraestructura** que dos clientes distintos no compartan límite.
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
incorrecto, responde 404.

| Métrica | Qué mide |
| --- | --- |
| `http.server.requests` | Latencia y estado por plantilla de ruta (errores 4xx/5xx) |
| `genlol.riot.solicitudes` | Uso de la cuota de Riot: cada intento, por cluster y resultado |
| `genlol.actualizaciones` | Actualizaciones por resultado (`exito`, `en_espera`, `fallo`) |
| `genlol.limites.rechazos` | Rechazos por límite, por nivel |
| `genlol.alertas` | Alertas disparadas, por tipo |

Ejemplo: `curl -H "Authorization: Bearer $METRICS_TOKEN" https://genlol-api-dev.onrender.com/metrics/genlol.riot.solicitudes`.

## Alertas

Cada 5 minutos (a demanda, con el tráfico: no hay jobs programados) se comparan los contadores con la
lectura anterior. Con 10 o más errores 5xx, o 5 o más Actualizaciones fallidas, se escribe una línea
`ALERTA <TIPO>` en nivel ERROR y suma `genlol.alertas`. Entre dos alertas del mismo tipo pasan al menos
30 minutos.

**Canal de aviso: pendiente de definir.** Hoy la alerta queda en los logs de Render y en la métrica.
