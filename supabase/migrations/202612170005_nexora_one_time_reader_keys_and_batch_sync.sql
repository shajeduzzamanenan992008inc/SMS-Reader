-- NexOra — Migration 0005
-- One-time atomic Reader Key consumption, idempotent activation recovery,
-- permanent key non-reuse enforcement, project soft-deactivation, and
-- idempotent batch payment sync RPCs.
-- Zero raw SMS columns, zero anonymous privileges, search_path locked.

-- 1. Extend nexora_projects with lifecycle deactivation tracking (preserves payments & consumed keys)
ALTER TABLE public.nexora_projects
    ADD COLUMN IF NOT EXISTS active boolean NOT NULL DEFAULT true,
    ADD COLUMN IF NOT EXISTS deleted_at timestamptz;

-- 2. One-Time Reader Key Registry (never stores raw unhashed secrets in public selectable state)
CREATE TABLE IF NOT EXISTS public.nexora_reader_keys (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id uuid NOT NULL REFERENCES public.nexora_projects(id) ON DELETE CASCADE,
    key_hash text NOT NULL UNIQUE CHECK (char_length(key_hash) = 64),
    key_prefix text NOT NULL CHECK (char_length(trim(key_prefix)) BETWEEN 2 AND 16),
    status text NOT NULL DEFAULT 'UNUSED' CHECK (status IN ('UNUSED', 'USED', 'REVOKED')),
    consumed_at timestamptz,
    consumed_by_user_id uuid REFERENCES auth.users(id),
    consumed_device_id text,
    recovery_proof_hash text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_nexora_reader_keys_project_status
    ON public.nexora_reader_keys (project_id, status);

ALTER TABLE public.nexora_reader_keys ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.nexora_reader_keys FORCE ROW LEVEL SECURITY;

REVOKE ALL ON public.nexora_reader_keys FROM PUBLIC, anon;
-- Authenticated members can inspect key status/prefix only; writes occur solely via SECURITY DEFINER RPC.
GRANT SELECT ON public.nexora_reader_keys TO authenticated;

DROP POLICY IF EXISTS nexora_reader_keys_select_member ON public.nexora_reader_keys;
CREATE POLICY nexora_reader_keys_select_member
    ON public.nexora_reader_keys
    FOR SELECT TO authenticated
    USING (public.is_nexora_project_member(project_id));

-- 3. Permanently block reverting a USED or REVOKED Reader Key back to UNUSED (even if Project is deleted/deactivated)
CREATE OR REPLACE FUNCTION public.prevent_nexora_reader_key_reactivation()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = pg_catalog, public
AS $$
BEGIN
    IF OLD.status IN ('USED', 'REVOKED') AND NEW.status = 'UNUSED' THEN
        RAISE EXCEPTION 'Consumed or revoked Reader Key cannot be restored to UNUSED'
            USING ERRCODE = '42501';
    END IF;
    IF OLD.status = 'USED' AND (
        NEW.consumed_at IS DISTINCT FROM OLD.consumed_at
        OR NEW.consumed_by_user_id IS DISTINCT FROM OLD.consumed_by_user_id
        OR NEW.consumed_device_id IS DISTINCT FROM OLD.consumed_device_id
        OR NEW.key_hash IS DISTINCT FROM OLD.key_hash
        OR NEW.project_id IS DISTINCT FROM OLD.project_id
    ) THEN
        RAISE EXCEPTION 'Consumed Reader Key attribution metadata is immutable'
            USING ERRCODE = '42501';
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION public.prevent_nexora_reader_key_reactivation() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_nexora_reader_keys_no_reactivation ON public.nexora_reader_keys;
CREATE TRIGGER trg_nexora_reader_keys_no_reactivation
    BEFORE UPDATE ON public.nexora_reader_keys
    FOR EACH ROW
    EXECUTE FUNCTION public.prevent_nexora_reader_key_reactivation();

-- 4. Atomic One-Time Reader Key Consumption + Idempotent Lost-Response Recovery RPC
CREATE OR REPLACE FUNCTION public.consume_nexora_reader_key(
    p_reader_key text,
    p_device_id text,
    p_recovery_proof text DEFAULT NULL
)
RETURNS TABLE (
    activated boolean,
    recovered boolean,
    project_id uuid,
    key_prefix text,
    status text,
    consumed_at timestamptz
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
    v_proj_active boolean := false;
    v_proj_deleted timestamptz;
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

    -- Atomic conditional update: only ONE concurrent caller can ever transition UNUSED -> USED.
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
        INSERT INTO public.nexora_reader_installations (project_id, device_id, key_fingerprint, revoked, last_seen_at)
        VALUES (v_consumed.project_id, v_clean_dev, left(v_key_hash, 16), false, now())
        ON CONFLICT ON CONSTRAINT nexora_reader_installations_project_id_device_id_key DO UPDATE
            SET key_fingerprint = EXCLUDED.key_fingerprint,
                revoked = false,
                last_seen_at = now();

        RETURN QUERY
        SELECT true, false, v_consumed.project_id, v_consumed.key_prefix, v_consumed.status, v_consumed.consumed_at;
        RETURN;
    END IF;

    -- Inspect non-updated state cleanly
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

    SELECT p.active, p.deleted_at INTO v_proj_active, v_proj_deleted
    FROM public.nexora_projects p
    WHERE p.id = v_existing.project_id;

    IF NOT COALESCE(v_proj_active, false) OR v_proj_deleted IS NOT NULL THEN
        RAISE EXCEPTION 'PROJECT_INACTIVE_OR_DELETED: Target project is inactive or deleted'
            USING ERRCODE = '42501';
    END IF;

    IF v_existing.status = 'REVOKED' THEN
        RAISE EXCEPTION 'READER_KEY_REVOKED: Reader Key has been revoked'
            USING ERRCODE = '42501';
    END IF;

    IF v_existing.status = 'USED' THEN
        -- Idempotent recovery strictly for the same authenticated user, same device, and matching nonce proof
        IF v_proof_hash IS NOT NULL
           AND v_existing.consumed_by_user_id = v_uid
           AND v_existing.consumed_device_id = v_clean_dev
           AND v_existing.recovery_proof_hash = v_proof_hash THEN
            RETURN QUERY
            SELECT true, true, v_existing.project_id, v_existing.key_prefix, v_existing.status, v_existing.consumed_at;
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

-- 5. Safe Project Deactivation RPC (never deletes/restores USED keys)
CREATE OR REPLACE FUNCTION public.deactivate_nexora_project(p_project_id uuid)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
BEGIN
    IF auth.uid() IS NULL OR NOT public.is_nexora_project_owner(p_project_id) THEN
        RAISE EXCEPTION 'Only project owner may deactivate a project'
            USING ERRCODE = '42501';
    END IF;

    UPDATE public.nexora_projects
    SET active = false,
        deleted_at = COALESCE(deleted_at, now()),
        updated_at = now()
    WHERE id = p_project_id;

    UPDATE public.nexora_reader_installations
    SET revoked = true
    WHERE project_id = p_project_id;

    RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION public.deactivate_nexora_project(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.deactivate_nexora_project(uuid) TO authenticated;

-- 6. Idempotent Sanitized Batch Payment Sync RPC (honors unique (project_id, idempotency_key) & RLS)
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
    v_amount numeric(14, 2);
    v_received_at bigint;
    v_idemp text;
    v_seal text;
    v_sender text;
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
        v_amount := NULLIF(v_item->>'amount', '')::numeric(14, 2);
        v_received_at := NULLIF(v_item->>'receivedAt', '')::bigint;
        v_idemp := btrim(COALESCE(v_item->>'idempotencyKey', ''));
        v_seal := btrim(COALESCE(v_item->>'integritySeal', ''));
        v_sender := NULLIF(left(btrim(COALESCE(v_item->>'sender', '')), 128), '');
        v_category := COALESCE(NULLIF(left(btrim(COALESCE(v_item->>'category', '')), 48), ''), 'MONEY_RECEIVED');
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
            project_id, trx, method, direction, amount, currency, sender,
            received_at, time_display, source_device_id, idempotency_key,
            integrity_seal, category, used, created_by
        )
        VALUES (
            p_project_id, v_trx, v_method, 'CREDIT', v_amount, 'BDT', v_sender,
            v_received_at, v_time_display, v_device_id, v_idemp,
            v_seal, v_category, false, v_uid
        )
        ON CONFLICT DO NOTHING
        RETURNING id INTO v_inserted_id;

        IF v_inserted_id IS NOT NULL THEN
            v_results := v_results || jsonb_build_array(jsonb_build_object(
                'idempotencyKey', v_idemp,
                'trx', v_trx,
                'status', 'SYNCED',
                'serverId', v_inserted_id::text,
                'used', false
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
                    'used', COALESCE(v_existing_used, false)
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
