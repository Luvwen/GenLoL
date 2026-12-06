-- Permisos del rol de la app (KAN-11). Flyway migra con el rol dueño del esquema
-- (DB_MIGRATIONS_USERNAME) y la app se conecta con un rol solo de datos (DB_USERNAME):
-- SELECT/INSERT/UPDATE/DELETE, sin DDL ni TRUNCATE. ${app_role} lo reemplaza Flyway.
DO $$
DECLARE
    v_app text := btrim($r$ ${app_role} $r$);  -- dollar-quote: una comilla en el valor no rompe el SQL
BEGIN
    IF v_app !~ '^[a-z_][a-z0-9_]{0,62}$' THEN
        RAISE EXCEPTION 'Nombre de rol de la app invalido: %', v_app;
    END IF;
    IF v_app = current_user THEN
        RAISE NOTICE 'La app usa el mismo rol que las migraciones: sin permisos que otorgar';
        RETURN;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_app) THEN
        RAISE EXCEPTION 'No existe el rol de la app "%": crearlo antes de migrar (docs/setup.md)', v_app;
    END IF;

    EXECUTE format('GRANT USAGE ON SCHEMA public TO %I', v_app);
    EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO %I', v_app);
    EXECUTE format('GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO %I', v_app);
    -- Tablas y secuencias que creen migraciones futuras.
    EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO %I', v_app);
    EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO %I', v_app);
    -- La tabla de historial de Flyway es solo del rol de migraciones.
    EXECUTE format('REVOKE ALL ON TABLE flyway_schema_history FROM %I', v_app);
END;
$$;
