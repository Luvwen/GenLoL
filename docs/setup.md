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

## Neon (una vez)

Plan gratis (Free). Por ahora solo hay entorno dev; prod se crea cuando la web esté completa y lista para monetizar.

1. Crear el proyecto `genlol` (región cercana a la de Render).
2. Usar el branch `main` para dev (prod será otro branch cuando haga falta).
3. Crear dos roles: `genlol_app` (lectura/escritura, lo usa la app) y `genlol_migrations` (dueño del esquema, solo para migraciones a partir de KAN-11).
4. Tomar el connection string y pasarlo a JDBC: `jdbc:postgresql://<host>/<db>?sslmode=require`.

## Render (una vez)

Todo en plan gratis: sin tarjeta y sin servicios pagos (ADR 0004).

1. New → Blueprint → elegir este repo: Render crea la API (`free`) y el static site de `render.yaml`.
2. Completar el Environment Group `genlol-dev` con los valores de Neon, la clave de Riot y `FRONTEND_ORIGINS` (la URL del static site).
3. dev se despliega solo cuando la CI pasa en `develop`.
4. La API gratis se duerme tras 15 min sin tráfico: la primera petición después tarda en responder.
5. Verificar: `https://genlol-api-dev.onrender.com/health` → `{"status":"UP"}` y lanzar el workflow **Smoke dev**.

## GitHub

El repo es público (ADR 0004): así la protección de ramas y GitHub Actions son gratis.

- Proteger `develop` y `main`: requerir PR y que pasen los checks **Backend**, **Frontend** y **Escaneo de secretos**.
- Activar Dependabot alerts y secret scanning / push protection en Settings → Code security.
