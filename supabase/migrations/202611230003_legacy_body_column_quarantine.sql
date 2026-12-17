-- NexOra — Migration 0003
-- Non-destructive privacy quarantine for legacy customer tables that may still possess
-- raw SMS body columns (sms_body, raw_body, body, message).
-- Does NOT blindly DROP production columns or wipe financial history; instead revokes
-- SELECT/INSERT/UPDATE column privileges from anon & authenticated roles.

DO $$
DECLARE
    tbl_name text;
    col_name text;
    has_sensitive_col boolean;
    target_tables text[] := ARRAY['nexora_payments', 'merchant_payments', 'sms_payments'];
    sensitive_cols text[] := ARRAY['sms_body', 'raw_body', 'body', 'message'];
BEGIN
    FOREACH tbl_name IN ARRAY target_tables LOOP
        IF EXISTS (
            SELECT 1 FROM information_schema.tables
            WHERE table_schema = 'public' AND table_name = tbl_name
        ) THEN
            EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY;', tbl_name);
            EXECUTE format('ALTER TABLE public.%I FORCE ROW LEVEL SECURITY;', tbl_name);
            EXECUTE format('REVOKE ALL ON public.%I FROM PUBLIC, anon;', tbl_name);

            has_sensitive_col := false;
            FOREACH col_name IN ARRAY sensitive_cols LOOP
                IF EXISTS (
                    SELECT 1 FROM information_schema.columns
                    WHERE table_schema = 'public'
                      AND table_name = tbl_name
                      AND column_name = col_name
                ) THEN
                    has_sensitive_col := true;
                    EXECUTE format(
                        'REVOKE SELECT (%I), INSERT (%I), UPDATE (%I) ON public.%I FROM PUBLIC, anon, authenticated;',
                        col_name, col_name, col_name, tbl_name
                    );
                END IF;
            END LOOP;

            -- In PostgreSQL, column-level REVOKE cannot override table-level GRANT SELECT/INSERT/UPDATE.
            -- When a legacy table contains any quarantined SMS body column (e.g. default Supabase GRANTS),
            -- revoke table-level client privileges non-destructively (owner/service_role retains archival access).
            IF has_sensitive_col THEN
                EXECUTE format('REVOKE ALL ON public.%I FROM PUBLIC, anon, authenticated;', tbl_name);
            END IF;
        END IF;
    END LOOP;
END
$$;
