-- NexOra — Migration 0007
-- Read-only Reader Key preflight verification, strict server-side reader_name &
-- normalized project-name consistency enforcement before key consumption,
-- and deep non-destructive schema diagnostics (tables, columns, types, constraints, indexes).
-- Zero destructive DDL, zero raw SMS columns.

-- 1. Record schema migration version 7
INSERT INTO public.nexora_schema_migrations (version, description, checksum, status)
VALUES
    (7, 'Preflight reader key validation, project-name consistency, and deep schema diagnostics', 'nexora-schema-v7', 'VERIFIED')
ON CONFLICT (version) DO UPDATE
    SET description = EXCLUDED.description,
        checksum = EXCLUDED.checksum,
        status = 'VERIFIED';

ALTER TABLE public.nexora_projects
    ALTER COLUMN schema_version SET DEFAULT 7;

UPDATE public.nexora_projects
SET schema_version = GREATEST(COALESCE(schema_version, 1), 7)
WHERE schema_version < 7 OR schema_version IS NULL;

-- 2. Deterministic identity text normalization helper
CREATE OR REPLACE FUNCTION public.normalize_nexora_identity_text(p_value text)
RETURNS text
LANGUAGE sql
IMMUTABLE
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
    SELECT lower(regexp_replace(btrim(COALESCE(p_value, '')), '\s+', ' ', 'g'));
$$;

REVOKE ALL ON FUNCTION public.normalize_nexora_identity_text(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.normalize_nexora_identity_text(text) TO authenticated;

-- 3. Read-only Reader Key preflight RPC (performs ZERO INSERT/UPDATE/DELETE)
CREATE OR REPLACE FUNCTION public.preflight_nexora_reader_key(
    p_reader_key text,
    p_device_id text,
    p_expected_project_name text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_clean_key text := upper(btrim(COALESCE(p_reader_key, '')));
    v_clean_dev text := btrim(COALESCE(p_device_id, ''));
    v_clean_expected text := NULLIF(btrim(COALESCE(p_expected_project_name, '')), '');
    v_key_hash text;
    v_existing public.nexora_reader_keys;
    v_proj public.nexora_projects;
    v_reader_name text;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authenticated session required to preflight Reader Key'
            USING ERRCODE = '42501';
    END IF;
    IF char_length(v_clean_key) < 4 OR char_length(v_clean_key) > 64 THEN
        RAISE EXCEPTION 'INVALID_READER_KEY_FORMAT: Reader Key length must be 4..64 characters'
            USING ERRCODE = '22023';
    END IF;
    IF char_length(v_clean_dev) < 1 OR char_length(v_clean_dev) > 128 THEN
        RAISE EXCEPTION 'INVALID_DEVICE_ID: device_id is required'
            USING ERRCODE = '22023';
    END IF;

    v_key_hash := encode(digest(convert_to(v_clean_key, 'UTF8'), 'sha256'), 'hex');

    SELECT * INTO v_existing
    FROM public.nexora_reader_keys k
    WHERE k.key_hash = v_key_hash;

    IF NOT FOUND THEN
        RETURN jsonb_build_object(
            'ok', false,
            'error_code', 'READER_KEY_NOT_FOUND',
            'key_status', 'MISSING'
        );
    END IF;

    IF NOT public.can_write_nexora_project(v_existing.project_id) THEN
        RETURN jsonb_build_object(
            'ok', false,
            'error_code', 'PERMISSION_DENIED'
        );
    END IF;

    SELECT * INTO v_proj
    FROM public.nexora_projects p
    WHERE p.id = v_existing.project_id;

    IF NOT COALESCE(v_proj.active, false) OR v_proj.deleted_at IS NOT NULL THEN
        RETURN jsonb_build_object(
            'ok', false,
            'error_code', 'PROJECT_INACTIVE_OR_DELETED',
            'project_id', v_proj.id,
            'key_status', v_existing.status
        );
    END IF;

    IF v_existing.status = 'REVOKED' THEN
        RETURN jsonb_build_object(
            'ok', false,
            'error_code', 'READER_KEY_REVOKED',
            'project_id', v_proj.id,
            'key_status', 'REVOKED'
        );
    END IF;

    IF v_existing.status = 'USED'
       AND (v_existing.consumed_by_user_id IS DISTINCT FROM v_uid
            OR v_existing.consumed_device_id IS DISTINCT FROM v_clean_dev) THEN
        RETURN jsonb_build_object(
            'ok', false,
            'error_code', 'READER_KEY_ALREADY_USED',
            'key_status', 'USED'
        );
    END IF;

    v_reader_name := NULLIF(btrim(COALESCE(v_existing.reader_name, '')), '');
    IF v_reader_name IS NULL THEN
        RETURN jsonb_build_object(
            'ok', false,
            'error_code', 'READER_NAME_NOT_CONFIGURED',
            'project_id', v_proj.id,
            'project_name', v_proj.display_name,
            'reader_id', v_existing.reader_id,
            'key_status', v_existing.status
        );
    END IF;

    IF v_clean_expected IS NOT NULL
       AND public.normalize_nexora_identity_text(v_proj.display_name)
           <> public.normalize_nexora_identity_text(v_clean_expected) THEN
        RETURN jsonb_build_object(
            'ok', false,
            'error_code', 'PROJECT_NAME_MISMATCH',
            'project_id', v_proj.id,
            'project_name', v_proj.display_name,
            'expected_project_name', v_clean_expected,
            'reader_id', v_existing.reader_id,
            'reader_name', v_reader_name,
            'key_status', v_existing.status
        );
    END IF;

    RETURN jsonb_build_object(
        'ok', true,
        'recoverable', (v_existing.status = 'USED'),
        'project_id', v_proj.id,
        'project_name', v_proj.display_name,
        'reader_id', v_existing.reader_id,
        'reader_name', v_reader_name,
        'reader_key_id', v_existing.id,
        'activation_status', 'ACTIVE',
        'key_status', v_existing.status,
        'database_provider', v_proj.database_provider,
        'schema_version', v_proj.schema_version
    );
END;
$$;

REVOKE ALL ON FUNCTION public.preflight_nexora_reader_key(text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.preflight_nexora_reader_key(text, text, text) TO authenticated;

-- 4. Upgrade consume_nexora_reader_key to reject missing reader_name or project_name mismatch
--    BEFORE marking the one-time key USED.
DROP FUNCTION IF EXISTS public.consume_nexora_reader_key(text, text, text);
DROP FUNCTION IF EXISTS public.consume_nexora_reader_key(text, text, text, text);

CREATE FUNCTION public.consume_nexora_reader_key(
    p_reader_key text,
    p_device_id text,
    p_recovery_proof text DEFAULT NULL,
    p_expected_project_name text DEFAULT NULL
)
RETURNS TABLE (
    activated boolean,
    recovered boolean,
    project_id uuid,
    project_name text,
    reader_id uuid,
    reader_name text,
    reader_key_id uuid,
    activation_status text,
    key_status text,
    key_prefix text,
    status text,
    consumed_at timestamptz,
    database_provider text,
    schema_version integer,
    created_at timestamptz,
    updated_at timestamptz
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_clean_key text := upper(btrim(COALESCE(p_reader_key, '')));
    v_clean_dev text := btrim(COALESCE(p_device_id, ''));
    v_clean_proof text := btrim(COALESCE(p_recovery_proof, ''));
    v_clean_expected text := NULLIF(btrim(COALESCE(p_expected_project_name, '')), '');
    v_key_hash text;
    v_proof_hash text := NULL;
    v_consumed public.nexora_reader_keys;
    v_existing public.nexora_reader_keys;
    v_proj public.nexora_projects;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authenticated session required to consume Reader Key'
            USING ERRCODE = '42501';
    END IF;
    IF char_length(v_clean_key) < 4 OR char_length(v_clean_key) > 64 THEN
        RAISE EXCEPTION 'INVALID_READER_KEY_FORMAT: Reader Key length must be 4..64 characters'
            USING ERRCODE = '22023';
    END IF;
    IF char_length(v_clean_dev) < 1 OR char_length(v_clean_dev) > 128 THEN
        RAISE EXCEPTION 'INVALID_DEVICE_ID: device_id is required'
            USING ERRCODE = '22023';
    END IF;

    v_key_hash := encode(digest(convert_to(v_clean_key, 'UTF8'), 'sha256'), 'hex');
    IF char_length(v_clean_proof) >= 8 THEN
        v_proof_hash := encode(digest(convert_to(v_clean_proof, 'UTF8'), 'sha256'), 'hex');
    END IF;

    -- Atomic conditional UPDATE: refuses to mark key USED if reader_name is unset
    -- or if p_expected_project_name mismatches canonical nexora_projects.display_name.
    UPDATE public.nexora_reader_keys k
    SET status = 'USED',
        consumed_at = now(),
        consumed_by_user_id = v_uid,
        consumed_device_id = v_clean_dev,
        recovery_proof_hash = v_proof_hash,
        updated_at = now()
    FROM public.nexora_projects p
    WHERE k.key_hash = v_key_hash
      AND k.status = 'UNUSED'
      AND k.project_id = p.id
      AND p.active = true
      AND p.deleted_at IS NULL
      AND public.can_write_nexora_project(k.project_id)
      AND NULLIF(btrim(COALESCE(k.reader_name, '')), '') IS NOT NULL
      AND (v_clean_expected IS NULL
           OR public.normalize_nexora_identity_text(p.display_name)
              = public.normalize_nexora_identity_text(v_clean_expected))
    RETURNING k.* INTO v_consumed;

    IF FOUND THEN
        SELECT * INTO v_proj FROM public.nexora_projects p WHERE p.id = v_consumed.project_id;
        INSERT INTO public.nexora_reader_installations (project_id, device_id, key_fingerprint, revoked, last_seen_at)
        VALUES (v_consumed.project_id, v_clean_dev, left(v_key_hash, 16), false, now())
        ON CONFLICT ON CONSTRAINT nexora_reader_installations_project_id_device_id_key DO UPDATE
            SET key_fingerprint = EXCLUDED.key_fingerprint,
                revoked = false,
                last_seen_at = now();

        RETURN QUERY
        SELECT true, false, v_consumed.project_id, v_proj.display_name,
               v_consumed.reader_id, btrim(v_consumed.reader_name), v_consumed.id,
               'ACTIVE'::text, v_consumed.status, v_consumed.key_prefix, v_consumed.status,
               v_consumed.consumed_at, v_proj.database_provider, v_proj.schema_version,
               v_proj.created_at, v_proj.updated_at;
        RETURN;
    END IF;

    SELECT * INTO v_existing
    FROM public.nexora_reader_keys k
    WHERE k.key_hash = v_key_hash;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'READER_KEY_NOT_FOUND: Reader Key does not exist'
            USING ERRCODE = 'P0002';
    END IF;

    IF NOT public.can_write_nexora_project(v_existing.project_id) THEN
        RAISE EXCEPTION 'PERMISSION_DENIED: Caller lacks write membership for target project'
            USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_proj
    FROM public.nexora_projects p
    WHERE p.id = v_existing.project_id;

    IF NOT COALESCE(v_proj.active, false) OR v_proj.deleted_at IS NOT NULL THEN
        RAISE EXCEPTION 'PROJECT_INACTIVE_OR_DELETED: Target project is inactive or deleted'
            USING ERRCODE = '42501';
    END IF;

    IF v_existing.status = 'REVOKED' THEN
        RAISE EXCEPTION 'READER_KEY_REVOKED: Reader Key has been revoked'
            USING ERRCODE = '42501';
    END IF;

    IF v_existing.status = 'USED' THEN
        IF v_proof_hash IS NOT NULL
           AND v_existing.consumed_by_user_id = v_uid
           AND v_existing.consumed_device_id = v_clean_dev
           AND v_existing.recovery_proof_hash = v_proof_hash THEN
            IF NULLIF(btrim(COALESCE(v_existing.reader_name, '')), '') IS NULL THEN
                RAISE EXCEPTION 'READER_NAME_NOT_CONFIGURED: Reader Key is missing canonical reader_name'
                    USING ERRCODE = '22023';
            END IF;
            IF v_clean_expected IS NOT NULL
               AND public.normalize_nexora_identity_text(v_proj.display_name)
                   <> public.normalize_nexora_identity_text(v_clean_expected) THEN
                RAISE EXCEPTION 'PROJECT_NAME_MISMATCH: Entered project name does not match canonical project name'
                    USING ERRCODE = '22023';
            END IF;
            RETURN QUERY
            SELECT true, true, v_existing.project_id, v_proj.display_name,
                   v_existing.reader_id, btrim(v_existing.reader_name), v_existing.id,
                   'ACTIVE'::text, v_existing.status, v_existing.key_prefix, v_existing.status,
                   v_existing.consumed_at, v_proj.database_provider, v_proj.schema_version,
                   v_proj.created_at, v_proj.updated_at;
            RETURN;
        END IF;

        RAISE EXCEPTION 'READER_KEY_ALREADY_USED: This one-time Reader Key has already been consumed'
            USING ERRCODE = '23505';
    END IF;

    IF NULLIF(btrim(COALESCE(v_existing.reader_name, '')), '') IS NULL THEN
        RAISE EXCEPTION 'READER_NAME_NOT_CONFIGURED: Reader Key is missing canonical reader_name'
            USING ERRCODE = '22023';
    END IF;

    IF v_clean_expected IS NOT NULL
       AND public.normalize_nexora_identity_text(v_proj.display_name)
           <> public.normalize_nexora_identity_text(v_clean_expected) THEN
        RAISE EXCEPTION 'PROJECT_NAME_MISMATCH: Entered project name does not match canonical project name'
            USING ERRCODE = '22023';
    END IF;

    RAISE EXCEPTION 'READER_KEY_CONSUMPTION_REJECTED'
        USING ERRCODE = '42501';
END;
$$;

REVOKE ALL ON FUNCTION public.consume_nexora_reader_key(text, text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.consume_nexora_reader_key(text, text, text, text) TO authenticated;

-- 5. Safe non-destructive schema auto-initialization & deep diagnostics RPC
CREATE OR REPLACE FUNCTION public.inspect_and_init_nexora_schema(
    p_project_id uuid,
    p_database_provider text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_required_tables text[] := ARRAY[
        'nexora_projects',
        'nexora_project_members',
        'nexora_reader_installations',
        'nexora_reader_keys',
        'nexora_payments',
        'nexora_schema_migrations'
    ];
    v_required_constraints text[] := ARRAY[
        'uq_nexora_payments_project_method_trx',
        'uq_nexora_payments_project_idempotency',
        'nexora_payments_direction_check'
    ];
    v_required_indexes text[] := ARRAY[
        'idx_nexora_payments_project_received_at',
        'idx_nexora_payments_project_used',
        'idx_nexora_payments_project_tx_type',
        'idx_nexora_payments_project_source_type',
        'idx_nexora_reader_keys_project_status',
        'idx_nexora_project_members_user_id'
    ];
    v_initialized_items text[] := ARRAY[]::text[];
    v_missing_tables text[];
    v_missing_cols text[];
    v_invalid_col_types text[];
    v_nullable_violations text[];
    v_missing_constraints text[];
    v_missing_indexes text[];
    v_provider text := NULLIF(upper(btrim(COALESCE(p_database_provider, ''))), '');
    v_schema_ver integer;
    v_ok boolean;
    v_identity jsonb;
BEGIN
    IF v_uid IS NULL OR p_project_id IS NULL OR NOT public.can_write_nexora_project(p_project_id) THEN
        RAISE EXCEPTION 'PERMISSION_DENIED: Caller lacks write membership for target project'
            USING ERRCODE = '42501';
    END IF;

    -- A. Safely ensure schema migration ledger table & baseline version entries exist
    IF to_regclass('public.nexora_schema_migrations') IS NULL THEN
        CREATE TABLE IF NOT EXISTS public.nexora_schema_migrations (
            version integer PRIMARY KEY CHECK (version > 0),
            description text NOT NULL CHECK (char_length(trim(description)) BETWEEN 1 AND 200),
            checksum text NOT NULL CHECK (char_length(trim(checksum)) BETWEEN 8 AND 128),
            status text NOT NULL DEFAULT 'APPLIED' CHECK (status IN ('APPLIED', 'VERIFIED')),
            applied_at timestamptz NOT NULL DEFAULT now()
        );
        ALTER TABLE public.nexora_schema_migrations ENABLE ROW LEVEL SECURITY;
        ALTER TABLE public.nexora_schema_migrations FORCE ROW LEVEL SECURITY;
        REVOKE ALL ON public.nexora_schema_migrations FROM PUBLIC, anon;
        GRANT SELECT ON public.nexora_schema_migrations TO authenticated;
        v_initialized_items := array_append(v_initialized_items, 'table:nexora_schema_migrations');
    END IF;

    IF NOT EXISTS (SELECT 1 FROM public.nexora_schema_migrations WHERE version = 7) THEN
        INSERT INTO public.nexora_schema_migrations (version, description, checksum, status)
        VALUES
            (1, 'Core projects, memberships, and reader installations', 'nexora-schema-v1', 'APPLIED'),
            (2, 'Project-scoped payment ledger without raw SMS columns', 'nexora-schema-v2', 'APPLIED'),
            (3, 'Legacy body column non-destructive quarantine', 'nexora-schema-v3', 'APPLIED'),
            (4, 'Owner bootstrap, strict RLS, and immutability hardening', 'nexora-schema-v4', 'APPLIED'),
            (5, 'One-time atomic Reader Key consumption and batch sync', 'nexora-schema-v5', 'APPLIED'),
            (6, 'Identity verification, debit/credit payment metadata, schema check', 'nexora-schema-v6', 'APPLIED'),
            (7, 'Preflight reader key validation, project-name consistency, and deep schema diagnostics', 'nexora-schema-v7', 'VERIFIED')
        ON CONFLICT (version) DO NOTHING;
        v_initialized_items := array_append(v_initialized_items, 'migration_ledger:v7');
    END IF;

    -- B. Safely add missing additive columns (never altering existing incompatible column types or dropping data)
    IF to_regclass('public.nexora_projects') IS NOT NULL THEN
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_projects' AND column_name = 'database_provider') THEN
            ALTER TABLE public.nexora_projects ADD COLUMN IF NOT EXISTS database_provider text NOT NULL DEFAULT 'SUPABASE_REST';
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_projects.database_provider');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_projects' AND column_name = 'schema_version') THEN
            ALTER TABLE public.nexora_projects ADD COLUMN IF NOT EXISTS schema_version integer NOT NULL DEFAULT 7;
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_projects.schema_version');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_projects' AND column_name = 'last_validated_at') THEN
            ALTER TABLE public.nexora_projects ADD COLUMN IF NOT EXISTS last_validated_at timestamptz;
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_projects.last_validated_at');
        END IF;
    END IF;

    IF to_regclass('public.nexora_reader_keys') IS NOT NULL THEN
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_reader_keys' AND column_name = 'reader_id') THEN
            ALTER TABLE public.nexora_reader_keys ADD COLUMN IF NOT EXISTS reader_id uuid NOT NULL DEFAULT gen_random_uuid();
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_reader_keys.reader_id');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_reader_keys' AND column_name = 'reader_name') THEN
            ALTER TABLE public.nexora_reader_keys ADD COLUMN IF NOT EXISTS reader_name text CHECK (reader_name IS NULL OR char_length(btrim(reader_name)) BETWEEN 1 AND 120);
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_reader_keys.reader_name');
        END IF;
    END IF;

    IF to_regclass('public.nexora_payments') IS NOT NULL THEN
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_payments' AND column_name = 'reader_id') THEN
            ALTER TABLE public.nexora_payments ADD COLUMN IF NOT EXISTS reader_id uuid;
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_payments.reader_id');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_payments' AND column_name = 'transaction_type') THEN
            ALTER TABLE public.nexora_payments ADD COLUMN IF NOT EXISTS transaction_type text NOT NULL DEFAULT 'PAYMENT_RECEIVED' CHECK (char_length(trim(transaction_type)) BETWEEN 1 AND 48);
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_payments.transaction_type');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_payments' AND column_name = 'receiver_number') THEN
            ALTER TABLE public.nexora_payments ADD COLUMN IF NOT EXISTS receiver_number text CHECK (receiver_number IS NULL OR char_length(receiver_number) <= 128);
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_payments.receiver_number');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_payments' AND column_name = 'account_number') THEN
            ALTER TABLE public.nexora_payments ADD COLUMN IF NOT EXISTS account_number text CHECK (account_number IS NULL OR char_length(account_number) <= 128);
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_payments.account_number');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_payments' AND column_name = 'transaction_at') THEN
            ALTER TABLE public.nexora_payments ADD COLUMN IF NOT EXISTS transaction_at bigint CHECK (transaction_at IS NULL OR transaction_at > 0);
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_payments.transaction_at');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_payments' AND column_name = 'original_timezone') THEN
            ALTER TABLE public.nexora_payments ADD COLUMN IF NOT EXISTS original_timezone text CHECK (original_timezone IS NULL OR char_length(original_timezone) <= 64);
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_payments.original_timezone');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_payments' AND column_name = 'sim_slot') THEN
            ALTER TABLE public.nexora_payments ADD COLUMN IF NOT EXISTS sim_slot integer CHECK (sim_slot IS NULL OR sim_slot IN (0, 1, 2));
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_payments.sim_slot');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_payments' AND column_name = 'source_type') THEN
            ALTER TABLE public.nexora_payments ADD COLUMN IF NOT EXISTS source_type text NOT NULL DEFAULT 'SMS' CHECK (source_type IN ('SMS', 'MANUAL'));
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_payments.source_type');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_payments' AND column_name = 'sync_status') THEN
            ALTER TABLE public.nexora_payments ADD COLUMN IF NOT EXISTS sync_status text NOT NULL DEFAULT 'SYNCED' CHECK (sync_status IN ('SYNCED', 'DELETED'));
            v_initialized_items := array_append(v_initialized_items, 'col:nexora_payments.sync_status');
        END IF;

        -- C. Safely ensure named constraints exist if missing
        IF NOT EXISTS (
            SELECT 1 FROM pg_constraint c JOIN pg_class t ON t.oid = c.conrelid JOIN pg_namespace n ON n.oid = t.relnamespace
            WHERE n.nspname = 'public' AND c.conname = 'nexora_payments_direction_check'
        ) THEN
            ALTER TABLE public.nexora_payments
                ADD CONSTRAINT nexora_payments_direction_check CHECK (direction IN ('CREDIT', 'DEBIT'));
            v_initialized_items := array_append(v_initialized_items, 'constraint:nexora_payments_direction_check');
        END IF;
        IF NOT EXISTS (
            SELECT 1 FROM pg_constraint c JOIN pg_class t ON t.oid = c.conrelid JOIN pg_namespace n ON n.oid = t.relnamespace
            WHERE n.nspname = 'public' AND c.conname = 'uq_nexora_payments_project_method_trx'
        ) THEN
            ALTER TABLE public.nexora_payments
                ADD CONSTRAINT uq_nexora_payments_project_method_trx UNIQUE (project_id, method, trx);
            v_initialized_items := array_append(v_initialized_items, 'constraint:uq_nexora_payments_project_method_trx');
        END IF;
        IF NOT EXISTS (
            SELECT 1 FROM pg_constraint c JOIN pg_class t ON t.oid = c.conrelid JOIN pg_namespace n ON n.oid = t.relnamespace
            WHERE n.nspname = 'public' AND c.conname = 'uq_nexora_payments_project_idempotency'
        ) THEN
            ALTER TABLE public.nexora_payments
                ADD CONSTRAINT uq_nexora_payments_project_idempotency UNIQUE (project_id, idempotency_key);
            v_initialized_items := array_append(v_initialized_items, 'constraint:uq_nexora_payments_project_idempotency');
        END IF;

        -- D. Safely create missing required indexes without touching data
        IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'public' AND indexname = 'idx_nexora_payments_project_received_at') THEN
            CREATE INDEX IF NOT EXISTS idx_nexora_payments_project_received_at ON public.nexora_payments (project_id, received_at DESC);
            v_initialized_items := array_append(v_initialized_items, 'index:idx_nexora_payments_project_received_at');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'public' AND indexname = 'idx_nexora_payments_project_used') THEN
            CREATE INDEX IF NOT EXISTS idx_nexora_payments_project_used ON public.nexora_payments (project_id, used, received_at DESC);
            v_initialized_items := array_append(v_initialized_items, 'index:idx_nexora_payments_project_used');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'public' AND indexname = 'idx_nexora_payments_project_tx_type') THEN
            CREATE INDEX IF NOT EXISTS idx_nexora_payments_project_tx_type ON public.nexora_payments (project_id, transaction_type, received_at DESC);
            v_initialized_items := array_append(v_initialized_items, 'index:idx_nexora_payments_project_tx_type');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'public' AND indexname = 'idx_nexora_payments_project_source_type') THEN
            CREATE INDEX IF NOT EXISTS idx_nexora_payments_project_source_type ON public.nexora_payments (project_id, source_type, received_at DESC);
            v_initialized_items := array_append(v_initialized_items, 'index:idx_nexora_payments_project_source_type');
        END IF;
    END IF;

    IF to_regclass('public.nexora_reader_keys') IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'public' AND indexname = 'idx_nexora_reader_keys_project_status') THEN
        CREATE INDEX IF NOT EXISTS idx_nexora_reader_keys_project_status ON public.nexora_reader_keys (project_id, status);
        v_initialized_items := array_append(v_initialized_items, 'index:idx_nexora_reader_keys_project_status');
    END IF;

    IF to_regclass('public.nexora_project_members') IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'public' AND indexname = 'idx_nexora_project_members_user_id') THEN
        CREATE INDEX IF NOT EXISTS idx_nexora_project_members_user_id ON public.nexora_project_members (user_id);
        v_initialized_items := array_append(v_initialized_items, 'index:idx_nexora_project_members_user_id');
    END IF;

    -- E. Post-init deep inspection matrix (tables, columns, types, nullability, constraints, indexes, version)
    SELECT COALESCE(array_agg(req), ARRAY[]::text[]) INTO v_missing_tables
    FROM unnest(v_required_tables) AS req
    WHERE NOT EXISTS (
        SELECT 1 FROM information_schema.tables t
        WHERE t.table_schema = 'public' AND t.table_name = req
    );

    WITH required_cols(tbl, col, expected_type, require_not_null) AS (
        VALUES
            ('nexora_projects', 'id', 'uuid', true),
            ('nexora_projects', 'display_name', 'text', true),
            ('nexora_projects', 'database_provider', 'text', true),
            ('nexora_projects', 'schema_version', 'integer', true),
            ('nexora_projects', 'active', 'boolean', true),
            ('nexora_project_members', 'project_id', 'uuid', true),
            ('nexora_project_members', 'user_id', 'uuid', true),
            ('nexora_project_members', 'role', 'text', true),
            ('nexora_reader_keys', 'project_id', 'uuid', true),
            ('nexora_reader_keys', 'key_hash', 'text', true),
            ('nexora_reader_keys', 'status', 'text', true),
            ('nexora_reader_keys', 'reader_id', 'uuid', true),
            ('nexora_reader_keys', 'reader_name', 'text', false),
            ('nexora_payments', 'project_id', 'uuid', true),
            ('nexora_payments', 'reader_id', 'uuid', false),
            ('nexora_payments', 'trx', 'text', true),
            ('nexora_payments', 'method', 'text', true),
            ('nexora_payments', 'direction', 'text', true),
            ('nexora_payments', 'transaction_type', 'text', true),
            ('nexora_payments', 'amount', 'numeric', true),
            ('nexora_payments', 'currency', 'text', true),
            ('nexora_payments', 'source_type', 'text', true),
            ('nexora_payments', 'received_at', 'bigint', true),
            ('nexora_payments', 'idempotency_key', 'text', true),
            ('nexora_payments', 'integrity_seal', 'text', true),
            ('nexora_payments', 'sync_status', 'text', true),
            ('nexora_schema_migrations', 'version', 'integer', true)
    ),
    joined AS (
        SELECT r.tbl, r.col, r.expected_type, r.require_not_null,
               c.data_type AS actual_type, c.is_nullable AS actual_nullable
        FROM required_cols r
        LEFT JOIN information_schema.columns c
          ON c.table_schema = 'public'
         AND c.table_name = r.tbl
         AND c.column_name = r.col
    )
    SELECT
        COALESCE(array_agg(tbl || '.' || col) FILTER (WHERE actual_type IS NULL), ARRAY[]::text[]),
        COALESCE(array_agg(tbl || '.' || col || ':' || actual_type || '!=' || expected_type) FILTER (WHERE actual_type IS NOT NULL AND actual_type <> expected_type), ARRAY[]::text[]),
        COALESCE(array_agg(tbl || '.' || col) FILTER (WHERE actual_type IS NOT NULL AND require_not_null AND actual_nullable <> 'NO'), ARRAY[]::text[])
    INTO v_missing_cols, v_invalid_col_types, v_nullable_violations
    FROM joined;

    SELECT COALESCE(array_agg(req_con), ARRAY[]::text[]) INTO v_missing_constraints
    FROM unnest(v_required_constraints) AS req_con
    WHERE NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = 'public'
          AND c.conname = req_con
    );

    SELECT COALESCE(array_agg(req_idx), ARRAY[]::text[]) INTO v_missing_indexes
    FROM unnest(v_required_indexes) AS req_idx
    WHERE NOT EXISTS (
        SELECT 1
        FROM pg_indexes idx
        WHERE idx.schemaname = 'public'
          AND idx.indexname = req_idx
    );

    SELECT COALESCE(MAX(version), 0) INTO v_schema_ver FROM public.nexora_schema_migrations;

    v_ok := (
        cardinality(v_missing_tables) = 0
        AND cardinality(v_missing_cols) = 0
        AND cardinality(v_invalid_col_types) = 0
        AND cardinality(v_nullable_violations) = 0
        AND cardinality(v_missing_constraints) = 0
        AND cardinality(v_missing_indexes) = 0
        AND v_schema_ver >= 7
    );

    IF v_ok THEN
        UPDATE public.nexora_projects
        SET database_provider = COALESCE(v_provider, database_provider),
            schema_version = GREATEST(COALESCE(schema_version, 1), v_schema_ver),
            last_validated_at = now(),
            updated_at = now()
        WHERE id = p_project_id;
    END IF;

    v_identity := public.verify_nexora_project_identity(p_project_id);

    RETURN jsonb_build_object(
        'ok', v_ok,
        'schema_version', v_schema_ver,
        'initialized_items', to_jsonb(v_initialized_items),
        'missing_tables', to_jsonb(v_missing_tables),
        'missing_columns', to_jsonb(v_missing_cols),
        'invalid_column_types', to_jsonb(v_invalid_col_types),
        'nullable_violations', to_jsonb(v_nullable_violations),
        'missing_constraints', to_jsonb(v_missing_constraints),
        'missing_indexes', to_jsonb(v_missing_indexes),
        'validated_at', now(),
        'identity', v_identity
    );
END;
$$;

REVOKE ALL ON FUNCTION public.inspect_and_init_nexora_schema(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.inspect_and_init_nexora_schema(uuid, text) TO authenticated;
