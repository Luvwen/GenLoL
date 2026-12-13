# Backfill de ítems, runas y hechizos (KAN-60)

Las Partidas guardadas antes de KAN-45 no tienen ítems, runas, hechizos ni nivel de campeón (V12 llegó
sin backfill). Este comando de una sola vez los pide a Match-V5 y los completa. La ingesta ya los guarda
en toda Partida nueva, y la métrica `genlol.partidas.sin_items` avisa si vuelve a quedar alguna sin ítems
(ver `observabilidad.md`).

## Qué hace y qué no

- Toma solo las Partidas **sin ninguna fila en `participante_item`** que el backfill todavía no revisó
  (`partida.items_revisados_en` nulo).
- Por cada una, pide el detalle a Match-V5, lo valida con `MapeoPartida` y, en **una transacción por
  Partida**, completa lo que falta. Solo agrega: `INSERT … ON CONFLICT DO NOTHING` en los ítems y
  `COALESCE` en las columnas. **No borra ni pisa** datos existentes.
- Marca cada Partida revisada: completada, o que Riot ya no tiene (404), mandó datos inválidos o no tiene
  ítems de nadie. Esas quedan **omitidas y contadas**, y no se vuelven a pedir.
- Si ningún PUUID de Riot coincide con los Participantes guardados (por ejemplo, cifrados con otra key),
  no completa nada y **no la marca**: cuenta como error y sigue en la métrica.
- Es **reanudable e idempotente**: si se corta, al relanzarlo sigue con las que faltan, y una segunda
  corrida no cambia datos ni llama a Riot.
- **Cuida la cuota**: un pedido cada `60 s / genlol.backfill-items.presupuesto-por-minuto` (30 por
  defecto: deja margen al tráfico de usuarios dentro de los 100 cada 2 minutos de la development key),
  más el limitador, los reintentos con `Retry-After` y el circuito del cliente de Riot. Si Riot no está
  disponible (circuito abierto, 429 largo) o rechaza la key, **se detiene** y se puede relanzar.
- Bloqueo de Postgres (`pg_try_advisory_lock`): dos corridas a la vez no se pisan.
- Logs solo con contadores e ids internos de Partida: nunca PUUID, Riot ID, URL ni la key.
- No completa `equipo_partida` (objetivos por equipo), que está fuera del alcance de KAN-60.

## Cómo correrlo

No hay ruta HTTP. Es la misma app con el perfil de Spring `backfill`, que arranca **sin servidor web**,
sin el recálculo de Notas y **sin migraciones de Flyway** (no toca el esquema antes de validar los
argumentos), corre el comando y termina. `--comando=items` es obligatorio: el mismo perfil corre también el backfill
de la build (`backfill-build.md`). Necesita la V15 aplicada: la aplica el despliegue de la API. Usa las mismas variables de entorno que la API
(`.env`, ver `setup.md`), incluida `RIOT_API_KEY`.

1. **Contar (solo lectura)**: no escribe ni llama a Riot.

   ```bash
   cd backend
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=backfill -Dspring-boot.run.arguments="--comando=items --dry-run"
   ```

2. **Copia de seguridad**: `scripts/backup-db.sh` y confirmar el `Backup OK`.

3. **Correr**: `--backup` con la ruta de esa copia (tiene que existir, no estar vacía y tener menos de
   24 h) y `--confirmar` con el host de la base que muestra el paso 1. Sin los dos, termina con error
   antes de tocar nada. `--max=N` limita cuántas Partidas procesa (sirve para probar con pocas).

   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=backfill \
     -Dspring-boot.run.arguments="--comando=items --backup=$HOME/GenLoL-backups/<archivo>.dump --confirmar=<host> --max=20"
   ```

4. Repetir sin `--max` hasta que el conteo del paso 1 dé 0, salvo las omitidas.

Primero en local o dev. **Antes de salir a producción (KAN-15) el conteo tiene que dar 0.** Producción
arranca con una base nueva, sin copiar la de dev, así que no hereda Partidas sin ítems.
