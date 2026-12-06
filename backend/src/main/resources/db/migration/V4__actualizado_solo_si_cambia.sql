-- actualizado_en cambia solo si cambió algún dato del Perfil (KAN-13). La ingesta hace upserts
-- sin cambios para obtener el id de un Perfil existente; no deben contar como modificación.
CREATE OR REPLACE FUNCTION marcar_actualizado() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF to_jsonb(NEW) - 'actualizado_en' IS DISTINCT FROM to_jsonb(OLD) - 'actualizado_en' THEN
        NEW.actualizado_en := now();
    ELSE
        NEW.actualizado_en := OLD.actualizado_en;
    END IF;
    RETURN NEW;
END;
$$;
