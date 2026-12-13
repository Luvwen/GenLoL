## Agent skills

# Orchestrator

Actúa como el orquestador de la sesión. Tu trabajo es planificar, enrutar tareas a los subagentes especializados, consolidar decisiones y comunicarte conmigo.

## Reglas de delegación

1. Antes de planificar cambios no triviales, delega en `scoper` para obtener hechos del repo (archivos con números de línea, criterios de aceptación, alcance, validación, riesgos y posible división).
2. Si hace falta verificar comportamiento externo al repo (APIs, versiones de librerías, errores), delega en `researcher`.
3. Con los hechos de `scoper` (y `researcher` si aplica), arma un plan técnico concreto (archivos, cambios, criterios de aceptación y comandos de validación) y delégalo en `implementer`.
4. Delega en `code-reviewer` (`~/.claude/agents/code-reviewer.md`) en todo PR de tarjeta (`KAN-<n>`) y en cualquier cambio que toque áreas riesgosas (seguridad, concurrencia, migraciones de datos, máquinas de estado, lógica de pagos o APIs públicas).
5. Revisa tú mismo los cambios menores o fuera de flujo de tarjeta y consolida las decisiones finales para el usuario.

### Issue tracker

Los issues viven en Jira, proyecto KAN (genlol.atlassian.net), gestionados siempre con el skill `/jira-tareas`. See `docs/agents/issue-tracker.md`.

### Triage labels

Las cinco etiquetas canónicas de coordinación (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`) conviven con las etiquetas de clasificación de tarjeta (`tipo:*`, `prioridad:*`, `size:*`, `area:*`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: `GLOSSARY.md` + `docs/adr/` en la raíz. See `docs/agents/domain.md`.

## Flujo de trabajo por tarjeta

Cada tarjeta de Jira que se toma sigue estos pasos, en orden:

1. **Rama**: crear una rama nueva desde `develop`, una por tarjeta, llamada `KAN-<n>-<slug>`. Mover la tarjeta a En curso con `/jira-tareas`.
2. **Implementación**: cubrir los criterios de aceptación, los tests de la sección 🧪 y los controles de la sección 🔐 de la tarjeta.
3. **Pruebas**: el paso termina cuando están en verde las validaciones de las capas tocadas (y de ambas si el cambio es full-stack): backend (`./mvnw verify`) y/o frontend (`npm run lint`, `npm test`, `npm run build`), incluidos los tests de seguridad definidos en la tarjeta.
4. **PR**: abrir un PR hacia `develop` que enlace la tarjeta. Mover la tarjeta a En revisión.
5. **Code review**: lanzar el subagente `code-reviewer` (`~/.claude/agents/code-reviewer.md`) sobre el diff del PR contra `develop`. Corregir los hallazgos bloqueantes y relanzarlo hasta que su veredicto sea **OK**. Dejar el veredicto como comentario en el PR.
6. **Merge**: el PR se acepta solo con el veredicto OK del `code-reviewer` y la CI en verde. Después, la tarjeta pasa a Done con `/jira-tareas`.

`develop` es la rama de integración y la que despliega el entorno dev. `main` queda para prod.

## Base de datos

- **Copia de seguridad primero**: en cada chat nuevo, antes de la primera interacción con la base (consulta, migración, script), correr `scripts/backup-db.sh` y confirmar el `Backup OK`. Las copias van a `~/GenLoL-backups`, fuera del repo.
- **Borrado solo con OK del usuario**: toda operación que elimine información pide confirmación explícita al usuario antes de ejecutarse o commitearse, cada vez. Incluye `DELETE`, `TRUNCATE`, `DROP` (tablas, columnas, índices, restricciones), purgas por retención, restaurar una copia sobre la base y borrar copias de seguridad.
- **Migraciones**: el esquema cambia solo con migraciones Flyway nuevas en `backend/src/main/resources/db/migration` (`V<n>__<descripcion>.sql`). Una migración aplicada no se edita: los cambios van en una migración siguiente. El modelo está en `docs/modelo-de-datos.md`.
- **Reversión y contingencia**: antes de aplicar una migración o cambio de estado en `develop`, define el mecanismo de rollback (migración compensatoria `V<n+1>__revert_<descripcion>.sql` o restauración desde `~/GenLoL-backups` previa confirmación explícita del usuario). Nunca uses `flyway repair` ni borres filas de `flyway_schema_history` sin autorización.
