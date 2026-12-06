#!/usr/bin/env bash
# Copia de seguridad de la base (Neon) con pg_dump, vía Docker.
# Uso: scripts/backup-db.sh            (lee las credenciales de .env)
# Destino: $GENLOL_BACKUP_DIR o ~/GenLoL-backups, FUERA del repo (es público).
# No borra copias anteriores: borrar información requiere consultar al usuario.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="${ENV_FILE:-$ROOT/.env}"
[ -f "$ENV_FILE" ] || { echo "No existe $ENV_FILE" >&2; exit 1; }

set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

for var in DB_URL DB_USERNAME DB_PASSWORD; do
  [ -n "${!var:-}" ] || { echo "Falta $var en $ENV_FILE" >&2; exit 1; }
done

# El rol de la app no lee flyway_schema_history: el dump usa el de migraciones si está.
user="${DB_MIGRATIONS_USERNAME:-$DB_USERNAME}"
password="${DB_MIGRATIONS_PASSWORD:-$DB_PASSWORD}"

# jdbc:postgresql://host/db?params  ->  host, db, params
rest="${DB_URL#jdbc:postgresql://}"
hostport="${rest%%/*}"
dbandparams="${rest#*/}"
dbname="${dbandparams%%\?*}"
host="${hostport%%:*}"
port=5432
[ "$hostport" != "$host" ] && port="${hostport#*:}"

BACKUP_DIR="${GENLOL_BACKUP_DIR:-$HOME/GenLoL-backups}"
mkdir -p "$BACKUP_DIR"
stamp="$(date +%Y%m%d-%H%M%S)"
file="genlol-${dbname}-${stamp}.dump"

export PGPASSWORD="$password"
# MSYS_NO_PATHCONV evita que Git Bash en Windows reescriba la ruta /backups.
MSYS_NO_PATHCONV=1 docker run --rm   -e PGPASSWORD   -v "$BACKUP_DIR:/backups"   postgres:18-alpine   pg_dump --format=custom --no-owner --no-privileges     --dbname="host=$host port=$port dbname=$dbname user=$user sslmode=require"     --file="/backups/$file"

size="$(du -h "$BACKUP_DIR/$file" | cut -f1)"
echo "Backup OK: $BACKUP_DIR/$file ($size)"
