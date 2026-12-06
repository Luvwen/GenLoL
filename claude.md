## Agent skills

### Issue tracker

Los issues viven en Jira, proyecto KAN (genlol.atlassian.net), gestionados siempre con el skill `/jira-tareas`. See `docs/agents/issue-tracker.md`.

### Triage labels

Las cinco etiquetas canónicas por defecto (needs-triage, needs-info, ready-for-agent, ready-for-human, wontfix), como labels de Jira. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: `GLOSSARY.md` + `docs/adr/` en la raíz. See `docs/agents/domain.md`.

## Flujo de trabajo por tarjeta

Cada tarjeta de Jira que se toma sigue estos pasos, en orden:

1. **Rama**: crear una rama nueva desde `develop`, una por tarjeta, llamada `KAN-<n>-<slug>`. Mover la tarjeta a En curso con `/jira-tareas`.
2. **Implementación**: cubrir los criterios de aceptación, los tests de la sección 🧪 y los controles de la sección 🔐 de la tarjeta.
3. **Pruebas**: el paso termina cuando backend (`./mvnw verify`) y frontend (`npm run lint`, `npm test`, `npm run build`) están en verde, incluidos los tests de seguridad.
4. **PR**: abrir un PR hacia `develop` que enlace la tarjeta. Mover la tarjeta a En revisión.
5. **Code review**: lanzar el subagente `code-reviewer` (`.claude/agents/code-reviewer.md`) sobre el diff del PR. Corregir lo que pida y relanzarlo hasta que su veredicto sea **OK**. Dejar el veredicto como comentario en el PR.
6. **Merge**: el PR se acepta solo con el veredicto OK del `code-reviewer` y la CI en verde. Después, la tarjeta pasa a Done con `/jira-tareas`.

`develop` es la rama de integración y la que despliega el entorno dev. `main` queda para prod.

## Base de datos

- **Copia de seguridad primero**: en cada chat nuevo, antes de la primera interacción con la base (consulta, migración, script), correr `scripts/backup-db.sh` y confirmar el `Backup OK`. Las copias van a `~/GenLoL-backups`, fuera del repo.
- **Borrado solo con OK del usuario**: toda operación que elimine información pide confirmación explícita al usuario antes de ejecutarse o commitearse, cada vez. Incluye `DELETE`, `TRUNCATE`, `DROP` (tablas, columnas, índices, restricciones), purgas por retención, restaurar una copia sobre la base y borrar copias de seguridad.
- **Migraciones**: el esquema cambia solo con migraciones Flyway nuevas en `backend/src/main/resources/db/migration` (`V<n>__<descripcion>.sql`). Una migración aplicada no se edita: los cambios van en una migración siguiente. El modelo está en `docs/modelo-de-datos.md`.
