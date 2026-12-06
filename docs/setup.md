# Setup

## Estructura

- `backend/`: API Spring Boot 4 (Java 25, Maven).
- `frontend/`: React + Vite + TypeScript.
- `render.yaml`: blueprint de Render (solo dev, plan gratis; ver ADR 0004).
- `.github/workflows/`: CI (`ci.yml`) y smoke E2E manual contra dev (`smoke-dev.yml`).

## Variables de entorno

Todas están documentadas en [`.env.example`](../.env.example). Si falta alguna obligatoria, el backend no arranca y lista las que faltan.

| Variable | Dónde | Secreta |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | backend | Sí |
| `RIOT_API_KEY` | backend (nunca en el frontend) | Sí |
| `FRONTEND_ORIGINS` | backend (CORS) | No |
| `PROXY_SALTOS` | backend (IP real para los límites; Render: 1) | No |
| `METRICS_TOKEN` | backend (acceso a `/metrics`) | Sí |
| `VITE_API_URL` | frontend (queda en el bundle) | No |

## Desarrollo local

Backend contra Postgres en Docker, sin Neon (requiere Docker):

```bash
cd backend
./mvnw spring-boot:test-run   # usa TestGenlolApiApplication + Testcontainers
```

Backend contra la base dev de Neon: exportar las variables de `.env.example` y `./mvnw spring-boot:run`.

Frontend:

```bash
cd frontend
npm ci
npm run dev        # http://localhost:5173
```

## Tests

```bash
cd backend && ./mvnw verify          # unitarios + integración (Testcontainers, requiere Docker)
cd frontend && npm run lint && npm test
SMOKE_BASE_URL=https://genlol-web-dev.onrender.com npm run e2e   # smoke contra dev
```

Sin Docker, los tests de integración se saltean en local; en la CI siempre corren.

Prueba manual contra la Riot API real (consume cuota de la clave; no corre en la CI):

```bash
set -a && . ./.env && set +a
cd backend && RIOT_SMOKE=true ./mvnw test-compile failsafe:integration-test -Dit.test=RiotClientRealIT
# Qué campos de estilo de juego (challenges) trae Match-v5 en cada cola evaluable (KAN-28):
cd backend && RIOT_SMOKE=true ./mvnw test-compile failsafe:integration-test -Dit.test=ChallengesRealIT
# Importación inicial real (guarda en un Postgres local de Testcontainers, no en Neon):
cd backend && RIOT_SMOKE=true ./mvnw test-compile failsafe:integration-test -Dit.test=ImportacionRealIT
```

El cliente de Riot (`com.genlol.api.riot`) respeta los límites de la development key (20/s y
100 cada 2 min, por cluster). Con la production key se ajustan en `genlol.riot.cliente.limites`.

## Neon (una vez)

Plan gratis (Free). Por ahora solo hay entorno dev; prod se crea cuando la web esté completa y lista para monetizar.

1. Crear el proyecto `genlol` (región cercana a la de Render).
2. Usar el branch `main` para dev (prod será otro branch cuando haga falta).
3. Tomar el connection string y pasarlo a JDBC: `jdbc:postgresql://<host>/<db>?sslmode=require`.
4. Separar roles (antes del primer despliegue con migraciones):
   - Migraciones y copia de seguridad: el rol dueño (`neondb_owner`) → `DB_MIGRATIONS_USERNAME` / `DB_MIGRATIONS_PASSWORD`.
   - App: un rol solo de datos, creado **por SQL** en el SQL Editor de Neon como `neondb_owner`
     (los roles creados desde la consola de Neon heredan `neon_superuser`, con más permisos de los necesarios):
     ```sql
     CREATE ROLE genlol_app LOGIN PASSWORD '<clave-larga-aleatoria>';
     ```
     → `DB_USERNAME=genlol_app` / `DB_PASSWORD`.
   - La migración `V3__permisos_app.sql` le da a `genlol_app` SELECT/INSERT/UPDATE/DELETE sobre las tablas (sin DDL ni TRUNCATE), también para las que creen migraciones futuras. Si el rol no existe, la migración falla y la app no arranca.
   - Si `DB_MIGRATIONS_*` no se define, todo corre con `DB_USERNAME` (sirve en local, no en Render).
   - V3 corre una sola vez: si los roles se separan o el rol de la app cambia **después** del primer
     despliegue, hay que darle los permisos con una migración nueva (copia de V3).

## Render (una vez)

Todo en plan gratis: sin tarjeta y sin servicios pagos (ADR 0004).

1. New → Blueprint → elegir este repo: Render crea la API (`free`) y el static site de `render.yaml`.
2. Completar el Environment Group `genlol-dev` con los valores de Neon, la clave de Riot, `FRONTEND_ORIGINS` (la URL del static site) y `METRICS_TOKEN` (un valor largo y aleatorio, p. ej. `openssl rand -hex 32`).
3. dev se despliega solo cuando la CI pasa en `develop`.
4. La API gratis se duerme tras 15 min sin tráfico: la primera petición después tarda en responder.
5. Verificar: `https://genlol-api-dev.onrender.com/health` → `{"status":"UP"}` y lanzar el workflow **Smoke dev**.

Cabeceras del static site (`render.yaml`, las revisa un test del frontend):
- **CSP**: `connect-src` e `img-src` abren solo `https://ddragon.leagueoflegends.com`, para los nombres e imágenes de campeones. El navegador los pide directo a Data Dragon, el CDN público de Riot (KAN-35), con la versión más reciente de `versions.json`, y los guarda 24 h en `localStorage`. Si Data Dragon falla, se ve "Campeón {id}". Esto envía la IP del visitante a Riot, y la política de privacidad (KAN-26) lo menciona.
- **Referrer-Policy: no-referrer**: las rutas llevan el Riot ID y no deben llegar a terceros.

## GitHub

El repo es público (ADR 0004): así la protección de ramas y GitHub Actions son gratis.

- Proteger `develop` y `main`: requerir PR y que pasen los checks **Backend**, **Frontend** y **Escaneo de secretos**.
- Activar Dependabot alerts y secret scanning / push protection en Settings → Code security.
