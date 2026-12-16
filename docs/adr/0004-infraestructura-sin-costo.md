# Infraestructura sin costo hasta ser autosustentable

GenLoL no paga infraestructura hasta que el producto se sostenga solo. Por eso todo corre en planes gratuitos: la API y el static site en Render Free, Postgres en Neon Free, y el repo es público para tener protección de ramas y GitHub Actions sin costo. De ahí salen tres renuncias deliberadas:

- No hay worker ni sincronización horaria en segundo plano (Render no tiene workers gratis). Las Partidas nuevas se traen con una Actualización a demanda desde el perfil.
- Hay un solo entorno (dev). Prod se crea cuando la web esté completa de punta a punta y lista para monetizar (a revisar).
- La API se duerme tras 15 minutos sin tráfico, así que la primera petición después de una pausa es lenta.

Cuando haya ingresos se revisan estas renuncias. La primera candidata es volver a la sincronización periódica.

Reemplazado parcialmente por ADR 0005 (snapshot Apex).
