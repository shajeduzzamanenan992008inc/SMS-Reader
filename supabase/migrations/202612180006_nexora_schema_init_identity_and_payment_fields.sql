-- NexOra — Migration 0006
-- Additive idempotent schema tracking, canonical project & reader identity,
-- verified debit/credit payment transaction metadata (SMS & MANUAL),
-- pre-sync schema validation & non-destructive initialization RPCs,
-- authorized project rename, and owner-scoped remote edit/delete RPCs.
-- Zero destructive DDL (no DROP TABLE / TRUNCATE / column drops), zero raw SMS columns.

-- 1. Schema migration ledger (non-destructive tracking without exposing secrets)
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

DROP POLICY IF EXISTS nexora_schema_migrations_select_auth ON public.nexora_schema_migrations;
CREATE POLICY nexora_schema_migrations_select_auth
    ON public.nexora_schema_migrations
    FOR SELECT TO authenticated
    USING (auth.uid() IS NOT NULL);

INSERT INTO public.nexora_schema_migrations (version, description, checksum, status)
VALUES
    (1, 'Core projects, memberships, and reader installations', 'nexora-schema-v1', 'APPLIED'),
    (2, 'Project-scoped payment ledger without raw SMS columns', 'nexora-schema-v2', 'APPLIED'),
    (3, 'Legacy body column non-destructive quarantine', 'nexora-schema-v3', 'APPLIED'),
    (4, 'Owner bootstrap, strict RLS, and immutability hardening', 'nexora-schema-v4', 'APPLIED'),
    (5, 'One-time atomic Reader Key consumption and batch sync', 'nexora-schema-v5', 'APPLIED'),
    (6, 'Identity verification, debit/credit payment metadata, schema check', 'nexora-schema-v6', 'VERIFIED')
ON CONFLICT (version) DO UPDATE
    SET description = EXCLUDED.description,
        checksum = EXCLUDED.checksum,
        status = 'VERIFIED';

-- 2. Extend nexora_projects with canonical provider & schema tracking
ALTER TABLE public.nexora_projects
    ADD COLUMN IF NOT EXISTS database_provider text NOT NULL DEFAULT 'SUPABASE_REST',
    ADD COLUMN IF NOT EXISTS schema_version integer NOT NULL DEFAULT 6,
    ADD COLUMN IF NOT EXISTS last_validated_at timestamptz;

UPDATE public.nexora_projects
SET schema_version = GREATEST(COALESCE(schema_version, 1), 6)
WHERE schema_version < 6 OR schema_version IS NULL;

-- 3. Extend nexora_reader_keys with canonical reader_id and nullable reader_name
--    (reader_name remains NULL unless explicitly populated by admin key generator; never fabricated)
ALTER TABLE public.nexora_reader_keys
    ADD COLUMN IF NOT EXISTS reader_id uuid NOT NULL DEFAULT gen_random_uuid(),
    ADD COLUMN IF NOT EXISTS reader_name text CHECK (reader_name IS NULL OR char_length(btrim(reader_name)) BETWEEN 1 AND 120);

-- 4. Extend nexora_payments additively for verified debit/credit types & MANUAL/SMS source tracking
DO $$
DECLARE
    v_conname text;
BEGIN
    FOR v_conname IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = 'public'
          AND t.relname = 'nexora_payments'
          AND c.contype = 'c'
          AND pg_get_constraintdef(c.oid) ~* '\ydirection\y'
    LOOP
        EXECUTE format('ALTER TABLE public.nexora_payments DROP CONSTRAINT IF EXISTS %I;', v_conname);
    END LOOP;
END
$$;

ALTER TABLE public.nexora_payments
    DROP CONSTRAINT IF EXISTS nexora_payments_direction_check;

ALTER TABLE public.nexora_payments
    ADD CONSTRAINT nexora_payments_direction_check CHECK (direction IN ('CREDIT', 'DEBIT'));

ALTER TABLE public.nexora_payments
    ADD COLUMN IF NOT EXISTS reader_id uuid,
    ADD COLUMN IF NOT EXISTS transaction_type text NOT NULL DEFAULT 'PAYMENT_RECEIVED'
        CHECK (char_length(trim(transaction_type)) BETWEEN 1 AND 48),
    ADD COLUMN IF NOT EXISTS receiver_number text
        CHECK (receiver_number IS NULL OR char_length(receiver_number) <= 128),
    ADD COLUMN IF NOT EXISTS account_number text
        CHECK (account_number IS NULL OR char_length(account_number) <= 128),
    ADD COLUMN IF NOT EXISTS transaction_at bigint
        CHECK (transaction_at IS NULL OR transaction_at > 0),
    ADD COLUMN IF NOT EXISTS original_timezone text
        CHECK (original_timezone IS NULL OR char_length(original_timezone) <= 64),
    ADD COLUMN IF NOT EXISTS sim_slot integer
        CHECK (sim_slot IS NULL OR sim_slot IN (0, 1, 2)),
    ADD COLUMN IF NOT EXISTS source_type text NOT NULL DEFAULT 'SMS'
        CHECK (source_type IN ('SMS', 'MANUAL')),
    ADD COLUMN IF NOT EXISTS sync_status text NOT NULL DEFAULT 'SYNCED'
        CHECK (sync_status IN ('SYNCED', 'DELETED'));

CREATE INDEX IF NOT EXISTS idx_nexora_payments_project_tx_type
    ON public.nexora_payments (project_id, transaction_type, received_at DESC);

CREATE INDEX IF NOT EXISTS idx_nexora_payments_project_source_type
    ON public.nexora_payments (project_id, source_type, received_at DESC);

-- 5. Update payment immutability trigger:
--    - SMS records keep strict immutability on financial & integrity columns.
--    - MANUAL records still lock trx, method, idempotency_key, integrity_seal, source_type, created_by, project_id,
--      while allowing project writers/owners to correct manual entry details cleanly.
CREATE OR REPLACE FUNCTION public.enforce_nexora_payment_immutability()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = pg_catalog, public
AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF auth.uid() IS NULL OR NEW.project_id IS NULL THEN
            RAISE EXCEPTION 'Payment records require authenticated caller and non-null project_id'
                USING ERRCODE = '42501';
        END IF;
        IF NOT public.can_write_nexora_project(NEW.project_id) THEN
            RAISE EXCEPTION 'Caller lacks write membership for target project'
                USING ERRCODE = '42501';
        END IF;
        NEW.created_by := auth.uid();
        NEW.used := false;
        RETURN NEW;
    END IF;

    IF NEW.project_id IS DISTINCT FROM OLD.project_id THEN
        RAISE EXCEPTION 'Cross-project reassignment of payment records is prohibited'
            USING ERRCODE = '42501';
    END IF;
    IF NEW.trx IS DISTINCT FROM OLD.trx
       OR NEW.method IS DISTINCT FROM OLD.method
       OR NEW.idempotency_key IS DISTINCT FROM OLD.idempotency_key
       OR NEW.integrity_seal IS DISTINCT FROM OLD.integrity_seal
       OR NEW.source_type IS DISTINCT FROM OLD.source_type
       OR NEW.created_by IS DISTINCT FROM OLD.created_by THEN
        RAISE EXCEPTION 'Immutable financial & integrity fields cannot be modified'
            USING ERRCODE = '42501';
    END IF;

    IF OLD.source_type = 'SMS' THEN
        IF NEW.direction IS DISTINCT FROM OLD.direction
           OR NEW.amount IS DISTINCT FROM OLD.amount
           OR NEW.currency IS DISTINCT FROM OLD.currency
           OR NEW.sender IS DISTINCT FROM OLD.sender
           OR NEW.received_at IS DISTINCT FROM OLD.received_at THEN
            RAISE EXCEPTION 'Immutable financial & integrity fields cannot be modified'
                USING ERRCODE = '42501';
        END IF;
    END IF;

    IF OLD.used = true AND (NEW.used = false OR NEW.used_by IS DISTINCT FROM OLD.used_by) THEN
        RAISE EXCEPTION 'Payment consumption state cannot revert or alter used_by after consumption'
            USING ERRCODE = '42501';
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION public.enforce_nexora_payment_immutability() FROM PUBLIC, anon, authenticated;

-- 6. Upgrade consume_nexora_reader_key to return canonical identity fields
--    (reader_name comes exclusively from backend record; NULL if absent)
DROP FUNCTION IF EXISTS public.consume_nexora_reader_key(text, text, text);
CREATE FUNCTION public.consume_nexora_reader_key(
    p_reader_key text,
    p_device_id text,
    p_recovery_proof text DEFAULT NULL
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
               v_consumed.reader_id, v_consumed.reader_name, v_consumed.id,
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
            RETURN QUERY
            SELECT true, true, v_existing.project_id, v_proj.display_name,
                   v_existing.reader_id, v_existing.reader_name, v_existing.id,
                   'ACTIVE'::text, v_existing.status, v_existing.key_prefix, v_existing.status,
                   v_existing.consumed_at, v_proj.database_provider, v_proj.schema_version,
                   v_proj.created_at, v_proj.updated_at;
            RETURN;
        END IF;

        RAISE EXCEPTION 'READER_KEY_ALREADY_USED: This one-time Reader Key has already been consumed'
            USING ERRCODE = '23505';
    END IF;

    RAISE EXCEPTION 'READER_KEY_CONSUMPTION_REJECTED'
        USING ERRCODE = '42501';
END;
$$;

REVOKE ALL ON FUNCTION public.consume_nexora_reader_key(text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.consume_nexora_reader_key(text, text, text) TO authenticated;

-- 7. Canonical identity inspection RPC (validates alignment before sync)
CREATE OR REPLACE FUNCTION public.verify_nexora_project_identity(p_project_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_proj public.nexora_projects;
    v_key public.nexora_reader_keys;
    v_has_key boolean := false;
    v_activation_status text;
BEGIN
    IF v_uid IS NULL OR p_project_id IS NULL OR NOT public.is_nexora_project_member(p_project_id) THEN
        RAISE EXCEPTION 'PERMISSION_DENIED: Authenticated project membership required'
            USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_proj
    FROM public.nexora_projects p
    WHERE p.id = p_project_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'PROJECT_NOT_FOUND'
            USING ERRCODE = 'P0002';
    END IF;

    SELECT * INTO v_key
    FROM public.nexora_reader_keys k
    WHERE k.project_id = p_project_id
      AND k.status = 'USED'
    ORDER BY k.consumed_at DESC NULLS LAST, k.updated_at DESC
    LIMIT 1;

    v_has_key := FOUND;

    IF v_proj.active AND v_proj.deleted_at IS NULL AND (NOT v_has_key OR v_key.status = 'USED') THEN
        v_activation_status := 'ACTIVE';
    ELSIF v_proj.deleted_at IS NOT NULL THEN
        v_activation_status := 'DELETED';
    ELSE
        v_activation_status := 'INACTIVE';
    END IF;

    RETURN jsonb_build_object(
        'project_id', v_proj.id,
        'project_name', v_proj.display_name,
        'reader_id', CASE WHEN v_has_key THEN v_key.reader_id ELSE NULL END,
        'reader_name', CASE WHEN v_has_key THEN v_key.reader_name ELSE NULL END,
        'reader_key_id', CASE WHEN v_has_key THEN v_key.id ELSE NULL END,
        'activation_status', v_activation_status,
        'key_status', CASE WHEN v_has_key THEN v_key.status ELSE 'UNBOUND' END,
        'database_provider', v_proj.database_provider,
        'schema_version', v_proj.schema_version,
        'active', v_proj.active,
        'deleted_at', v_proj.deleted_at,
        'created_at', v_proj.created_at,
        'updated_at', v_proj.updated_at
    );
END;
$$;

REVOKE ALL ON FUNCTION public.verify_nexora_project_identity(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.verify_nexora_project_identity(uuid) TO authenticated;

-- 8. Safe, non-destructive pre-sync schema inspection & migration state verification RPC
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
    v_required_pay_cols text[] := ARRAY[
        'project_id', 'trx', 'method', 'direction', 'amount', 'currency',
        'transaction_type', 'source_type', 'received_at', 'integrity_seal'
    ];
    v_missing_tables text[];
    v_missing_cols text[];
    v_provider text := NULLIF(upper(btrim(COALESCE(p_database_provider, ''))), '');
    v_schema_ver integer;
    v_identity jsonb;
BEGIN
    IF v_uid IS NULL OR p_project_id IS NULL OR NOT public.can_write_nexora_project(p_project_id) THEN
        RAISE EXCEPTION 'PERMISSION_DENIED: Caller lacks write membership for target project'
            USING ERRCODE = '42501';
    END IF;

    SELECT COALESCE(array_agg(req), ARRAY[]::text[]) INTO v_missing_tables
    FROM unnest(v_required_tables) AS req
    WHERE NOT EXISTS (
        SELECT 1 FROM information_schema.tables t
        WHERE t.table_schema = 'public' AND t.table_name = req
    );

    SELECT COALESCE(array_agg(col), ARRAY[]::text[]) INTO v_missing_cols
    FROM unnest(v_required_pay_cols) AS col
    WHERE NOT EXISTS (
        SELECT 1 FROM information_schema.columns c
        WHERE c.table_schema = 'public' AND c.table_name = 'nexora_payments' AND c.column_name = col
    );

    SELECT COALESCE(MAX(version), 6) INTO v_schema_ver FROM public.nexora_schema_migrations;

    IF cardinality(v_missing_tables) = 0 AND cardinality(v_missing_cols) = 0 THEN
        UPDATE public.nexora_projects
        SET database_provider = COALESCE(v_provider, database_provider),
            schema_version = GREATEST(COALESCE(schema_version, 1), v_schema_ver),
            last_validated_at = now(),
            updated_at = now()
        WHERE id = p_project_id;
    END IF;

    v_identity := public.verify_nexora_project_identity(p_project_id);

    RETURN jsonb_build_object(
        'ok', (cardinality(v_missing_tables) = 0 AND cardinality(v_missing_cols) = 0),
        'schema_version', v_schema_ver,
        'missing_tables', to_jsonb(v_missing_tables),
        'missing_columns', to_jsonb(v_missing_cols),
        'validated_at', now(),
        'identity', v_identity
    );
END;
$$;

REVOKE ALL ON FUNCTION public.inspect_and_init_nexora_schema(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.inspect_and_init_nexora_schema(uuid, text) TO authenticated;

-- 9. Authorized canonical project rename RPC (updates backend and returns updated identity)
CREATE OR REPLACE FUNCTION public.rename_nexora_project(
    p_project_id uuid,
    p_new_name text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_clean_name text := btrim(COALESCE(p_new_name, ''));
BEGIN
    IF auth.uid() IS NULL OR p_project_id IS NULL OR NOT public.is_nexora_project_owner(p_project_id) THEN
        RAISE EXCEPTION 'Only project owner may rename a project'
            USING ERRCODE = '42501';
    END IF;
    IF char_length(v_clean_name) < 1 OR char_length(v_clean_name) > 120 THEN
        RAISE EXCEPTION 'INVALID_PROJECT_NAME: Project name must be 1..120 characters'
            USING ERRCODE = '22023';
    END IF;

    UPDATE public.nexora_projects
    SET display_name = v_clean_name,
        updated_at = now()
    WHERE id = p_project_id;

    RETURN public.verify_nexora_project_identity(p_project_id);
END;
$$;

REVOKE ALL ON FUNCTION public.rename_nexora_project(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.rename_nexora_project(uuid, text) TO authenticated;

-- 10. Upgrade ingest_nexora_payments_batch to accept full verified payment fields (CREDIT/DEBIT, SMS/MANUAL)
CREATE OR REPLACE FUNCTION public.ingest_nexora_payments_batch(
    p_project_id uuid,
    p_records jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_item jsonb;
    v_trx text;
    v_method text;
    v_direction text;
    v_tx_type text;
    v_currency text;
    v_amount numeric(14, 2);
    v_balance numeric(14, 2);
    v_received_at bigint;
    v_tx_at bigint;
    v_tz text;
    v_sim_slot integer;
    v_source_type text;
    v_reader_id uuid;
    v_idemp text;
    v_seal text;
    v_sender text;
    v_receiver text;
    v_account text;
    v_category text;
    v_time_display text;
    v_device_id text;
    v_existing_id uuid;
    v_existing_used boolean;
    v_inserted_id uuid;
    v_results jsonb := '[]'::jsonb;
    v_proj_active boolean := false;
    v_proj_deleted timestamptz;
BEGIN
    IF v_uid IS NULL OR p_project_id IS NULL OR NOT public.can_write_nexora_project(p_project_id) THEN
        RAISE EXCEPTION 'Caller lacks write membership for target project'
            USING ERRCODE = '42501';
    END IF;

    SELECT p.active, p.deleted_at INTO v_proj_active, v_proj_deleted
    FROM public.nexora_projects p
    WHERE p.id = p_project_id;

    IF NOT COALESCE(v_proj_active, false) OR v_proj_deleted IS NOT NULL THEN
        RAISE EXCEPTION 'PROJECT_INACTIVE_OR_DELETED: Target project is deleted or paused'
            USING ERRCODE = '42501';
    END IF;

    IF p_records IS NULL OR jsonb_typeof(p_records) <> 'array' THEN
        RAISE EXCEPTION 'p_records must be a JSON array'
            USING ERRCODE = '22023';
    END IF;

    FOR v_item IN SELECT value FROM jsonb_array_elements(p_records)
    LOOP
        IF (v_item ? 'body') OR (v_item ? 'sms_body') OR (v_item ? 'raw_body')
           OR (v_item ? 'message') OR (v_item ? 'otp') OR (v_item ? 'pin') OR (v_item ? 'auth_code') THEN
            RAISE EXCEPTION 'Forbidden raw SMS or authentication field in sync batch'
                USING ERRCODE = '42501';
        END IF;

        v_trx := btrim(COALESCE(v_item->>'trx', ''));
        v_method := lower(btrim(COALESCE(v_item->>'method', '')));
        v_direction := upper(COALESCE(NULLIF(btrim(v_item->>'direction'), ''), 'CREDIT'));
        IF v_direction NOT IN ('CREDIT', 'DEBIT') THEN
            v_direction := 'CREDIT';
        END IF;
        v_tx_type := upper(COALESCE(NULLIF(left(btrim(COALESCE(v_item->>'transactionType', '')), 48), ''), 'PAYMENT_RECEIVED'));
        v_currency := upper(COALESCE(NULLIF(left(btrim(COALESCE(v_item->>'currency', '')), 8), ''), 'BDT'));
        v_amount := NULLIF(v_item->>'amount', '')::numeric(14, 2);
        v_balance := NULLIF(v_item->>'balance', '')::numeric(14, 2);
        IF v_balance IS NOT NULL AND v_balance < 0 THEN
            v_balance := NULL;
        END IF;
        v_received_at := NULLIF(v_item->>'receivedAt', '')::bigint;
        v_tx_at := NULLIF(v_item->>'transactionAt', '')::bigint;
        IF v_tx_at IS NOT NULL AND v_tx_at <= 0 THEN
            v_tx_at := NULL;
        END IF;
        v_tz := NULLIF(left(btrim(COALESCE(v_item->>'originalTimezone', '')), 64), '');
        v_sim_slot := NULLIF(v_item->>'simSlot', '')::integer;
        IF v_sim_slot IS NOT NULL AND v_sim_slot NOT IN (0, 1, 2) THEN
            v_sim_slot := NULL;
        END IF;
        v_source_type := upper(COALESCE(NULLIF(btrim(v_item->>'sourceType'), ''), 'SMS'));
        IF v_source_type NOT IN ('SMS', 'MANUAL') THEN
            v_source_type := 'SMS';
        END IF;
        v_reader_id := NULL;
        BEGIN
            v_reader_id := NULLIF(btrim(COALESCE(v_item->>'readerId', '')), '')::uuid;
        EXCEPTION WHEN OTHERS THEN
            v_reader_id := NULL;
        END;

        v_idemp := btrim(COALESCE(v_item->>'idempotencyKey', ''));
        v_seal := btrim(COALESCE(v_item->>'integritySeal', ''));
        v_sender := NULLIF(left(btrim(COALESCE(v_item->>'sender', '')), 128), '');
        v_receiver := NULLIF(left(btrim(COALESCE(v_item->>'receiverNumber', '')), 128), '');
        v_account := NULLIF(left(btrim(COALESCE(v_item->>'accountNumber', '')), 128), '');
        v_category := COALESCE(NULLIF(left(btrim(COALESCE(v_item->>'category', '')), 48), ''), v_tx_type);
        v_time_display := NULLIF(left(btrim(COALESCE(v_item->>'timeDisplay', '')), 64), '');
        v_device_id := NULLIF(left(btrim(COALESCE(v_item->>'sourceDeviceId', '')), 128), '');

        IF v_idemp = '' OR v_trx = '' OR v_method = '' OR v_amount IS NULL OR v_amount <= 0
           OR v_received_at IS NULL OR v_received_at <= 0 OR char_length(v_seal) < 16 THEN
            v_results := v_results || jsonb_build_array(jsonb_build_object(
                'idempotencyKey', v_idemp,
                'trx', v_trx,
                'status', 'REJECTED',
                'error', 'INVALID_RECORD'
            ));
            CONTINUE;
        END IF;

        v_inserted_id := NULL;
        INSERT INTO public.nexora_payments (
            project_id, reader_id, trx, method, direction, transaction_type, amount, currency,
            sender, receiver_number, account_number, balance, received_at, transaction_at,
            original_timezone, time_display, sim_slot, source_type, sync_status,
            source_device_id, idempotency_key, integrity_seal, category, used, created_by
        )
        VALUES (
            p_project_id, v_reader_id, v_trx, v_method, v_direction, v_tx_type, v_amount, v_currency,
            v_sender, v_receiver, v_account, v_balance, v_received_at, v_tx_at,
            v_tz, v_time_display, v_sim_slot, v_source_type, 'SYNCED',
            v_device_id, v_idemp, v_seal, v_category, false, v_uid
        )
        ON CONFLICT DO NOTHING
        RETURNING id INTO v_inserted_id;

        IF v_inserted_id IS NOT NULL THEN
            v_results := v_results || jsonb_build_array(jsonb_build_object(
                'idempotencyKey', v_idemp,
                'trx', v_trx,
                'status', 'SYNCED',
                'serverId', v_inserted_id::text,
                'used', false,
                'sourceType', v_source_type
            ));
        ELSE
            SELECT np.id, np.used INTO v_existing_id, v_existing_used
            FROM public.nexora_payments np
            WHERE np.project_id = p_project_id
              AND (np.idempotency_key = v_idemp OR (np.method = v_method AND np.trx = v_trx))
            LIMIT 1;

            IF v_existing_id IS NOT NULL THEN
                v_results := v_results || jsonb_build_array(jsonb_build_object(
                    'idempotencyKey', v_idemp,
                    'trx', v_trx,
                    'status', 'DUPLICATE_SYNCED',
                    'serverId', v_existing_id::text,
                    'used', COALESCE(v_existing_used, false),
                    'sourceType', v_source_type
                ));
            ELSE
                v_results := v_results || jsonb_build_array(jsonb_build_object(
                    'idempotencyKey', v_idemp,
                    'trx', v_trx,
                    'status', 'REJECTED',
                    'error', 'CONFLICT'
                ));
            END IF;
        END IF;
    END LOOP;

    RETURN v_results;
END;
$$;

REVOKE ALL ON FUNCTION public.ingest_nexora_payments_batch(uuid, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.ingest_nexora_payments_batch(uuid, jsonb) TO authenticated;

-- 11. Authorized payment metadata update & owner-only remote deletion RPCs
CREATE OR REPLACE FUNCTION public.update_nexora_payment_metadata(
    p_project_id uuid,
    p_trx text,
    p_patch jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_clean_trx text := btrim(COALESCE(p_trx, ''));
    v_row public.nexora_payments;
    v_next_amount numeric(14, 2);
BEGIN
    IF v_uid IS NULL OR p_project_id IS NULL OR NOT public.can_write_nexora_project(p_project_id) THEN
        RAISE EXCEPTION 'Caller lacks write membership for target project'
            USING ERRCODE = '42501';
    END IF;
    IF p_patch IS NULL OR jsonb_typeof(p_patch) <> 'object' THEN
        RAISE EXCEPTION 'p_patch must be a JSON object'
            USING ERRCODE = '22023';
    END IF;
    IF (p_patch ? 'body') OR (p_patch ? 'sms_body') OR (p_patch ? 'raw_body')
       OR (p_patch ? 'message') OR (p_patch ? 'otp') OR (p_patch ? 'pin') OR (p_patch ? 'auth_code') THEN
        RAISE EXCEPTION 'Forbidden raw SMS or authentication field in update patch'
            USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_row
    FROM public.nexora_payments np
    WHERE np.project_id = p_project_id AND np.trx = v_clean_trx
    LIMIT 1;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'PAYMENT_NOT_FOUND'
            USING ERRCODE = 'P0002';
    END IF;

    IF v_row.source_type = 'MANUAL' AND (p_patch ? 'amount') THEN
        v_next_amount := NULLIF(p_patch->>'amount', '')::numeric(14, 2);
    ELSE
        v_next_amount := v_row.amount;
    END IF;

    UPDATE public.nexora_payments np
    SET transaction_type = CASE
            WHEN p_patch ? 'transactionType' THEN COALESCE(NULLIF(upper(btrim(p_patch->>'transactionType')), ''), np.transaction_type)
            ELSE np.transaction_type
        END,
        receiver_number = CASE
            WHEN p_patch ? 'receiverNumber' THEN NULLIF(left(btrim(p_patch->>'receiverNumber'), 128), '')
            ELSE np.receiver_number
        END,
        account_number = CASE
            WHEN p_patch ? 'accountNumber' THEN NULLIF(left(btrim(p_patch->>'accountNumber'), 128), '')
            ELSE np.account_number
        END,
        balance = CASE
            WHEN p_patch ? 'balance' THEN NULLIF(p_patch->>'balance', '')::numeric(14, 2)
            ELSE np.balance
        END,
        sender = CASE
            WHEN np.source_type = 'MANUAL' AND (p_patch ? 'sender') THEN NULLIF(left(btrim(p_patch->>'sender'), 128), '')
            ELSE np.sender
        END,
        amount = COALESCE(v_next_amount, np.amount),
        time_display = CASE
            WHEN p_patch ? 'timeDisplay' THEN NULLIF(left(btrim(p_patch->>'timeDisplay'), 64), '')
            ELSE np.time_display
        END
    WHERE np.id = v_row.id
    RETURNING * INTO v_row;

    RETURN jsonb_build_object(
        'updated', true,
        'id', v_row.id,
        'trx', v_row.trx,
        'updated_at', v_row.updated_at
    );
END;
$$;

REVOKE ALL ON FUNCTION public.update_nexora_payment_metadata(uuid, text, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.update_nexora_payment_metadata(uuid, text, jsonb) TO authenticated;

CREATE OR REPLACE FUNCTION public.delete_nexora_payment_remote(
    p_project_id uuid,
    p_trx text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_deleted_count integer := 0;
BEGIN
    IF auth.uid() IS NULL OR p_project_id IS NULL OR NOT public.is_nexora_project_owner(p_project_id) THEN
        RAISE EXCEPTION 'Only project owner may delete remote payment records'
            USING ERRCODE = '42501';
    END IF;

    DELETE FROM public.nexora_payments
    WHERE project_id = p_project_id
      AND trx = btrim(COALESCE(p_trx, ''));

    GET DIAGNOSTICS v_deleted_count = ROW_COUNT;

    RETURN jsonb_build_object(
        'deleted', (v_deleted_count > 0),
        'count', v_deleted_count,
        'trx', btrim(COALESCE(p_trx, ''))
    );
END;
$$;

REVOKE ALL ON FUNCTION public.delete_nexora_payment_remote(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_nexora_payment_remote(uuid, text) TO authenticated;
