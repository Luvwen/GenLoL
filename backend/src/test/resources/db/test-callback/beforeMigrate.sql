-- Solo tests: crea el rol de la app antes de migrar, como se hace a mano en Neon (docs/setup.md).
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'genlol_test_app') THEN
        CREATE ROLE genlol_test_app NOLOGIN;
    END IF;
END;
$$;
