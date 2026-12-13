# Backfill de la build (KAN-69)

Las Partidas guardadas antes de KAN-69 no tienen runas completas, orden de compra ni habilidades. Este
comando manual los pide a Match-V5 y los completa. También completa las Partidas nuevas que se importaron
sin el orden porque Riot falló en ese momento.

## Qué hace y qué no

- Toma las Partidas con `partida.build_revisada_en` nulo.
- Hace **dos pedidos por Partida**: el detalle (runas) y la cronología (compras y habilidades). Guarda en
  **una transacción por Partida**.
- **Solo agrega**: si un Participante ya tiene su fila en `participante_build`, completa lo que falta y no
  pisa nada. No borra.
- Marca cada Partida revisada. Si Riot ya no tiene la Partida, queda sin build. Si solo falta la
  cronología, o es inválida o Riot la rechaza, queda con las runas. Los dos casos cuentan como **omitidas** y no se vuelven
  a pedir.
- Si ningún PUUID de Riot coincide con los guardados (por ejemplo, cifrados con otra key), no completa
  nada y **no la marca**: cuenta como error.
- Es **reanudable e idempotente**: si se corta, al relanzarlo sigue con las que faltan.
- **Cuida la cuota**: un pedido cada `60 s / genlol.backfill-build.presupuesto-por-minuto` (30 por
  defecto, o sea 15 Partidas por minuto). Si Riot rechaza la key o no responde por tres Partidas
  seguidas, **se detiene** y se puede relanzar. Un fallo suelto cuenta como error, queda pendiente y sigue
  con la próxima.
- Comparte el bloqueo con el backfill de ítems: gastan la misma cuota y no corren a la vez.
- Logs solo con contadores e ids internos de Partida: nunca PUUID, Riot ID, URL ni la key.

**Supuesto sin confirmar**: Riot no documenta cuánto tiempo conserva las cronologías ni si existen para
todas las colas. Por eso un 404 se trata como "sin orden" y no como un error. Conviene probar primero con
`--max=20` y mirar cuántas quedan omitidas.

## Cómo correrlo

Igual que el de ítems (`backfill-items.md`): mismo perfil de Spring `backfill`, mismas variables de
entorno y mismas protecciones. `--comando` es obligatorio y elige cuál corre. Necesita la V17 aplicada,
que la aplica el despliegue de la API, y una `RIOT_API_KEY` vigente.

1. **Contar (solo lectura)**: no escribe ni llama a Riot.

   ```bash
   cd backend
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=backfill \
     -Dspring-boot.run.arguments="--comando=build --dry-run"
   ```

2. **Copia de seguridad**: `scripts/backup-db.sh` y confirmar el `Backup OK`.

3. **Correr**, primero con pocas:

   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=backfill \
     -Dspring-boot.run.arguments="--comando=build --backup=$HOME/GenLoL-backups/<archivo>.dump --confirmar=<host> --max=20"
   ```

4. Repetir sin `--max` hasta que el conteo del paso 1 dé 0.
