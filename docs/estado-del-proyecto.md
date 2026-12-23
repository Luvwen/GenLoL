# Estado del proyecto GenLoL

Punto de control al **6 de diciembre de 2026** (rama `develop`, commit `2de04af`). Resume qué está hecho, con qué se construyó, cómo está armado y cómo se trabaja. El detalle de cada tema está en los documentos enlazados.

GenLoL es una web para ver qué tan bien jugaste cada partida de League of Legends: busca un Perfil por Riot ID, importa sus Partidas desde la Riot API, les pone una Nota y un Puesto y describe el estilo de juego de cada jugador.

---

## 1. Features implementadas

Todas están mergeadas en `develop` y desplegadas en el entorno dev (Render). Cada fila es una tarjeta de Jira (proyecto KAN) cerrada con code review y CI en verde.

### Fundaciones técnicas

| Tarjeta | Qué quedó hecho |
| --- | --- |
| KAN-10 | Esqueleto backend y frontend, CI en GitHub Actions y despliegue en Render Free. |
| KAN-11 | Modelo de datos en Postgres con migraciones Flyway, integridad en la base y roles separados (migraciones / app). |

### Ingesta de datos de Riot

| Tarjeta | Qué quedó hecho |
| --- | --- |
| KAN-12 | Cliente de la Riot API (Account-v1 y Match-v5): enrutamiento por región, límite de tasa, reintentos, circuit breaker y errores tipados. |
| KAN-13 | Importación inicial de las últimas 20 Partidas al buscar un Perfil por primera vez (idempotente, una transacción por Partida). |
| KAN-14 | Actualización del Perfil a demanda, con cooldown en la base y tope global. |
| KAN-28 | Captura de los datos de estilo de juego de cada Participante. |
| KAN-35 | Nombres e imágenes de campeones desde Data Dragon. |

### Motor de evaluación v1

| Tarjeta | Qué quedó hecho |
| --- | --- |
| KAN-16 / KAN-17 | Fórmula v1 (pesos por Rol) que calcula la Nota (0 a 10) y el Puesto de cada Participante. |
| KAN-18 | Desglose métrica por métrica de la Nota, contra el promedio de la Partida. |
| KAN-19 | Recálculo de todas las Notas en segundo plano al publicar una versión nueva de la Fórmula. |

### Web app (post-partida)

| Tarjeta | Qué quedó hecho |
| --- | --- |
| KAN-20 | API REST de lectura: Perfil, historial paginado y detalle de Partida. |
| KAN-21 | Frontend base: sistema de diseño, i18n (ES/EN) y selector de región. |
| KAN-22 | Búsqueda por Riot ID y región. |
| KAN-23 | Perfil con historial de Partidas. |
| KAN-24 | Detalle de Partida con Nota, Puesto y Desglose de cada Participante. |

### Rasgos de estilo de juego (épica KAN-27, cerrada)

| Tarjeta | Qué quedó hecho |
| --- | --- |
| KAN-29 | Clasificación de rasgos (Fortalezas y Puntos débiles) contra la media del personaje y Rol. |
| KAN-31 / KAN-33 | Rasgos de cada Participante en el detalle de Partida (API y pantalla). |
| KAN-32 / KAN-34 | Rasgos de un jugador con un personaje: endpoint y pantalla "Tu estilo con…". |
| KAN-36 | Tests del cálculo acumulado de medias (backfill y concurrencia). |

### Calidad y lanzamiento

| Tarjeta | Qué quedó hecho |
| --- | --- |
| KAN-25 | Límites por IP, logs sin datos personales con correlación por petición, métricas protegidas y alertas en logs. |
| KAN-26 | Aviso legal de Riot en el pie, Política de privacidad y Términos de uso (ES/EN). |

### Pendiente

- **KAN-15 (production key de Riot):** en Refinamiento, postergada a propósito. Hoy se usa la development key.
- **Lista de exclusión de Perfiles borrados:** no existe; está documentada como límite en la política de privacidad.
- **Entorno de producción:** se crea cuando la web esté completa y lista para monetizar ([ADR 0004](adr/0004-infraestructura-sin-costo.md)).

---

## 2. Dependencias

### Backend (`backend/pom.xml`)

| Dependencia | Versión | Para qué |
| --- | --- | --- |
| Java | 25 | Lenguaje y runtime. |
| Spring Boot (parent) | 4.2.0 | Framework base. |
| `spring-boot-starter-webmvc` | (Boot) | API REST. |
| `spring-boot-starter-validation` | (Boot) | Validación de parámetros. |
| `spring-boot-starter-data-jpa` | (Boot) | Entidades JPA, usadas para validar que el código coincida con el esquema (`ddl-auto: validate`). Las consultas usan `JdbcClient`. |
| `spring-boot-starter-actuator` | (Boot) | `/health` y métricas (Micrometer). |
| `spring-boot-starter-flyway` + `flyway-database-postgresql` | (Boot) | Migraciones del esquema. |
| `postgresql` | (Boot) | Driver JDBC. |
| `springdoc-openapi-starter-webmvc-api` | 3.2.1 | Contrato OpenAPI (`/v3/api-docs`, apagado en prod). |
| `spring-boot-configuration-processor` | (Boot) | Metadatos de las propiedades `genlol.*`. |
| Jackson 3 (`tools.jackson`) | (Boot) | JSON. |

**Tests:**

| Dependencia | Versión | Para qué |
| --- | --- | --- |
| `spring-boot-starter-*-test` | (Boot) | JUnit 5, AssertJ, Mockito y MockMvc. |
| `spring-boot-testcontainers`, `testcontainers-junit-jupiter`, `testcontainers-postgresql` | (Boot) | Postgres 18 real en Docker para los tests de integración. |
| `wiremock-standalone` | 3.13.1 | Simula la Riot API. |
| `maven-failsafe-plugin` | (Boot) | Separa los tests de integración (`*IT`) de los unitarios. |

### Frontend (`frontend/package.json`)

**Runtime:**

| Dependencia | Versión | Para qué |
| --- | --- | --- |
| `react` / `react-dom` | ^19.3 | Interfaz. |
| `react-router` | ^7.18 | Rutas (data router). |

**Desarrollo y tests:**

| Dependencia | Versión | Para qué |
| --- | --- | --- |
| `vite` + `@vitejs/plugin-react` | ^8.4 / ^6.3 | Dev server y build. |
| `typescript` | ~7.0 | Tipado estricto. |
| `oxlint` | ^1.94 | Linter. |
| `vitest` + `jsdom` | ^5.1 / ^29.1 | Tests unitarios y de componentes. |
| `@testing-library/react`, `user-event`, `jest-dom` | ^16.3 / ^14.6 / ^8.0 | Tests desde el punto de vista del usuario. |
| `axe-core` | ^4.14 | Accesibilidad en los tests unitarios. |
| `@playwright/test` + `@axe-core/playwright` | ^1.65 / ^4.14 | E2E en navegador real, con accesibilidad y responsive. |
| `@types/*` | — | Tipos de Node y React. |

Node ≥ 24.

### Servicios externos

| Servicio | Uso | Plan |
| --- | --- | --- |
| Riot Games API (Account-v1, Match-v5) | Origen de los datos de juego. | Development key. |
| Data Dragon (Riot) | Nombres e imágenes de campeones, cargados desde el navegador; el catálogo de ítems, desde la API (KAN-108). | Público. |
| Render | API (Docker) y sitio estático, región EE. UU. | Free. |
| Neon | Postgres 18 administrado, región EE. UU. | Free. |
| GitHub + GitHub Actions | Repo público, protección de ramas, CI y escaneo de secretos (gitleaks, GitGuardian). | Free. |
| Jira (genlol.atlassian.net) | Tablero KAN: épicas y tarjetas. | Free. |

---

## 3. Arquitectura y decisiones

### Vista general

```
Navegador (React SPA, Render static)
   │  HTTPS / JSON (problem+json en errores)
   ▼
API Spring Boot (Render web, Docker, 1 instancia)
   ├── Filtros: correlación → límites por IP → métricas → cabeceras de seguridad
   ├── Controladores REST (lectura, actualización)
   ├── Servicios de dominio (ingesta, evaluación, rasgos)
   ├── Repositorios (JdbcClient sobre SQL explícito)
   └── Cliente Riot (tasa, reintentos, circuito)
   │                                   │
   ▼                                   ▼
Postgres 18 (Neon)                 Riot API
```

Es un **monolito modular**: un solo backend desplegable, organizado por módulos de negocio, y una SPA separada. No hay workers ni jobs programados: todo ocurre dentro de las peticiones o en tareas en segundo plano lanzadas al arrancar ([ADR 0004](adr/0004-infraestructura-sin-costo.md)).

### Estructura de carpetas

```
GenLoL/
├── backend/                     Spring Boot (Java 25, Maven)
│   ├── Dockerfile               Build multi-etapa, usuario sin privilegios
│   └── src/main/java/com/genlol/api/
│       ├── config/              Propiedades, cabeceras de seguridad, CORS
│       ├── riot/                Cliente de la Riot API
│       ├── ingesta/             Importación y Actualización de Perfiles
│       ├── evaluacion/          Fórmula, motor de Nota/Puesto, recálculo
│       ├── estilo/              Rasgos de estilo y medias por personaje y Rol
│       ├── lectura/             API REST de lectura y contratos de respuesta
│       ├── limites/             Límites por IP
│       ├── observabilidad/      Correlación, métricas, alertas, privacidad de logs
│       ├── modelo/              Entidades JPA (validación del esquema)
│       └── web/                 Manejo centralizado de errores
│   └── src/main/resources/db/migration/   V1 … V10 (Flyway)
├── frontend/                    React + Vite + TypeScript
│   ├── src/api/                 Cliente HTTP, tipos de contrato, Data Dragon
│   ├── src/componentes/         Componentes reutilizables (sistema de diseño)
│   ├── src/paginas/             Una pantalla por ruta
│   ├── src/i18n/                Diccionarios ES/EN y contexto de idioma
│   ├── src/legal/               Textos y página de privacidad y términos
│   └── e2e/                     Tests de Playwright
├── docs/                        Setup, modelo de datos, API, observabilidad, ADRs
├── scripts/backup-db.sh         Copia de seguridad de la base
├── GLOSSARY.md                  Vocabulario del dominio
├── render.yaml                  Infraestructura como código (Render Blueprint)
└── .github/workflows/           CI y smoke test de dev
```

Cada módulo del backend tiene su propio `package-info.java` que explica su responsabilidad.

### Patrones de diseño

**Backend:**

| Patrón | Dónde | Por qué |
| --- | --- | --- |
| Paquetes por funcionalidad (package-by-feature) | `ingesta`, `evaluacion`, `estilo`, … | Cada módulo agrupa su controlador, servicio y repositorio; los cambios quedan localizados. |
| Controlador → Servicio → Repositorio | Todos los módulos | Separa HTTP, reglas de negocio y acceso a datos. |
| Repositorio con SQL explícito (`JdbcClient`) | `*Repositorio` | Control total sobre las consultas, los upserts y los locks; JPA solo valida el esquema. |
| Núcleo funcional puro | `MotorDeEvaluacion`, `Clasificador` | Misma entrada, misma salida: fácil de testear y de recalcular. |
| DTOs inmutables (`record`) y mapeadores | `Respuestas`, `MapeoPartida`, `MapeoRasgos` | El contrato público no expone entidades, PUUID ni ids internos. |
| Configuración tipada | `*Properties` | Todos los parámetros (`genlol.*`) validados al arrancar. |
| Cadena de filtros | `FiltroCorrelacion`, `FiltroLimites`, `FiltroMetricas`, `SecurityHeadersFilter` | Las reglas transversales quedan fuera de los controladores. |
| Manejo de errores centralizado | `ErroresApi` | Todos los errores salen como `problem+json` con un `codigo` estable y mensajes genéricos. |
| Resiliencia del cliente Riot | `LimitadorDeTasa`, `PoliticaDeReintentos`, `Circuito` | Respeta la cuota de Riot y corta rápido cuando Riot falla. |
| Idempotencia y concurrencia en la base | Upserts `ON CONFLICT`, reserva con `UPDATE … WHERE` | Reintentar o recibir peticiones simultáneas no duplica ni corrompe datos. |
| Deduplicación de trabajo en curso | `ImportacionService` | Dos búsquedas simultáneas del mismo Perfil comparten una sola importación. |
| Versionado de reglas | Fórmula versionada + versión de lectura | Cambiar la Fórmula recalcula todo sin mezclar versiones ([ADR 0002](adr/0002-recalcular-notas-al-cambiar-formula.md)). |

**Frontend:**

| Patrón | Dónde | Por qué |
| --- | --- | --- |
| Páginas y componentes | `paginas/`, `componentes/` | Pantallas por ruta sobre un sistema de diseño propio. |
| Capa de API tipada | `api/` | Un único cliente HTTP con manejo de errores, cancelación (`AbortSignal`) y tipos del contrato. |
| Contexto de idioma | `i18n/idioma.tsx` | `useIdioma().t(clave)` con paridad ES/EN verificada por tests. |
| Rutas como funciones | `rutas.ts` | Las URLs se arman en un solo lugar. |

### Decisiones clave

**Producto:**
- **Evaluación por etapas:** la v1 compara a cada jugador contra los demás de la Partida ([ADR 0001](adr/0001-evaluacion-por-etapas.md)).
- **Recalcular al cambiar la Fórmula:** todo el historial queda comparable ([ADR 0002](adr/0002-recalcular-notas-al-cambiar-formula.md)).
- **Sin publicidad** ([ADR 0003](adr/0003-sin-publicidad.md)).
- **Rasgos de estilo desligados de la Nota:** se comparan contra la media del personaje y Rol, se calculan al leer y no influyen en la Nota.
- **Rango de terceros bajo demanda (KAN-79):** reemplaza la decisión "sin rango de terceros" de KAN-44 y KAN-37. La pestaña Equipos pide `GET /partidas/{id}/rangos`, con caché, menor prioridad que las búsquedas y su propio límite por IP (ver [api-lectura.md](api-lectura.md)).

**Infraestructura:**
- **Costo cero hasta ser autosustentable:** planes gratuitos, un solo entorno (dev), sin workers; la Actualización es a demanda ([ADR 0004](adr/0004-infraestructura-sin-costo.md)).
- **Despliegue continuo en dev:** Render despliega `develop` solo cuando la CI pasa. `main` queda para producción.

**Datos** (detalle en [modelo-de-datos.md](modelo-de-datos.md)):
- **Normalización:** 3FN; no se guarda nada derivable.
- **Claves:** sustitutas, con la clave de Riot como `UNIQUE`.
- **Perfil por PUUID:** el Riot ID puede cambiar.
- **Integridad en la propia base:** `CHECK`, FKs a catálogos, triggers diferidos.
- **Esquema:** solo cambia con migraciones Flyway nuevas; Flyway no puede vaciar la base y la app se conecta con un rol sin permisos de DDL.
- **Borrados:** siempre con OK explícito, con copia de seguridad previa.

**Seguridad y privacidad** (detalle en [observabilidad.md](observabilidad.md)):
- **Sin login ni cookies.**
- **Límites por IP**, con la IP real tomada de un proxy confiable.
- **Logs sin datos personales:** sin Riot ID, PUUID ni IP; un seudónimo HMAC en su lugar.
- **Métricas** protegidas con token.
- **Navegador:** CSP estricta y `Referrer-Policy: no-referrer`.
- **Contenedor:** sin root.
- **Escaneo de secretos** en la CI.

**Elección de librerías:**
- **Spring Boot:** ecosistema maduro para APIs, integración directa con Flyway, Actuator y Testcontainers.
- **`JdbcClient` en lugar de consultas JPA:** el dominio depende de upserts, CTEs y orden de locks, que se expresan mejor en SQL.
- **Testcontainers + WireMock:** tests de integración contra un Postgres real y una Riot API simulada, sin depender de servicios externos.
- **React + Vite + TypeScript:** SPA liviana, build rápido y tipado estricto. Pocas dependencias de runtime: no hay librería de estado, de UI ni de i18n.
- **Oxlint:** linter rápido sin configuración pesada.
- **Vitest + Testing Library + Playwright + axe:** tests centrados en el comportamiento del usuario, con la accesibilidad verificada automáticamente.

---

## 4. Modalidad de trabajo

El proyecto sigue un **desarrollo guiado por especificaciones (SDD)**: cada cambio parte de una tarjeta de Jira que funciona como especificación, y los tests forman parte de esa especificación.

No es TDD estricto: no se sigue el ciclo rojo-verde-refactor test por test. Los tests se escriben junto con el código, dentro de la misma tarjeta, y la tarjeta no se cierra sin ellos.

### La tarjeta como especificación

Cada tarjeta se redacta antes de programar y tiene siempre las mismas secciones:
- descripción y casos de uso;
- criterios de aceptación como casillas verificables;
- tests necesarios (cantidad y tipo: unitarios, integración, E2E);
- aspectos de seguridad y su mitigación;
- prioridad, tamaño (S a XL), dependencias y épica.

Las épicas tienen alcance, criterios de éxito y un registro de decisiones con fecha. Antes de cerrar una épica, una auditoría verifica que todas sus tarjetas estén completas y que el alcance quede cubierto.

### Flujo por tarjeta

1. Rama `KAN-<n>-<slug>` desde `develop`; la tarjeta pasa a En curso.
2. Implementación de los criterios de aceptación, los tests y los controles de seguridad de la tarjeta.
3. Todo en verde:
   - backend: `./mvnw verify`, que corre unitarios e integración con Testcontainers;
   - frontend: `npm run lint`, `npm test`, `npm run build` y Playwright.
4. PR hacia `develop` que enlaza la tarjeta; la tarjeta pasa a En revisión.
5. Code review con un agente revisor (`~/.claude/agents/code-reviewer.md`). Revisa corrección, tests, seguridad, vocabulario del dominio, alcance y calidad, y se repite hasta el veredicto OK, que queda como comentario en el PR.
6. Squash merge con veredicto OK y CI en verde; la tarjeta pasa a Done con sus criterios marcados.

### Prácticas de apoyo

- **Lenguaje del dominio:** [GLOSSARY.md](../GLOSSARY.md) define los términos (Perfil, Partida, Nota, Puesto, Rasgo…). El código, la UI y las tarjetas los usan igual.
- **Decisiones registradas:** las decisiones difíciles de revertir van como ADR en [docs/adr/](adr/); las de cada épica, en su sección de decisiones.
- **Base de datos protegida:** copia de seguridad al inicio de cada sesión de trabajo, migraciones solo hacia adelante y ningún borrado sin OK explícito.
- **Documentación junto al código:** cada tarjeta actualiza los documentos de `docs/` que toca.
- **Trabajo asistido por IA:** Claude Code implementa las tarjetas, gestiona Jira mediante agentes especializados (analista, redactor, QA, seguridad, gestor, auditor) y pide confirmación antes de publicar, mergear o borrar.
