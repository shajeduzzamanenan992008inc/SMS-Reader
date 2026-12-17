-- NexOra — Migration 0004
-- Resolves circular project-owner bootstrap safely without weakening RLS,
-- locks SECURITY DEFINER search_path + EXECUTE privileges, enforces sole-owner protection,
-- and hardens immutable financial + project-isolation invariants on nexora_payments.

-- 1. Harden SECURITY DEFINER helper functions from Migration 0001:
--    Fixed search_path = pg_catalog, public and restricted EXECUTE strictly to authenticated.
CREATE OR REPLACE FUNCTION public.is_nexora_project_member(target_project_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
    SELECT auth.uid() IS NOT NULL
       AND target_project_id IS NOT NULL
       AND EXISTS (
           SELECT 1
           FROM public.nexora_project_members m
           WHERE m.project_id = target_project_id
             AND m.user_id = auth.uid()
       );
$$;

CREATE OR REPLACE FUNCTION public.can_write_nexora_project(target_project_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
    SELECT auth.uid() IS NOT NULL
       AND target_project_id IS NOT NULL
       AND EXISTS (
           SELECT 1
           FROM public.nexora_project_members m
           WHERE m.project_id = target_project_id
             AND m.user_id = auth.uid()
             AND m.role IN ('owner', 'reader')
       );
$$;

CREATE OR REPLACE FUNCTION public.is_nexora_project_owner(target_project_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
    SELECT auth.uid() IS NOT NULL
       AND target_project_id IS NOT NULL
       AND EXISTS (
           SELECT 1
           FROM public.nexora_project_members m
           WHERE m.project_id = target_project_id
             AND m.user_id = auth.uid()
             AND m.role = 'owner'
       );
$$;

REVOKE ALL ON FUNCTION public.is_nexora_project_member(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.can_write_nexora_project(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.is_nexora_project_owner(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.is_nexora_project_member(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.can_write_nexora_project(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.is_nexora_project_owner(uuid) TO authenticated;

-- 2. Enforce caller-derived ownership before project INSERT/UPDATE
CREATE OR REPLACE FUNCTION public.enforce_nexora_project_owner_bootstrap()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF auth.uid() IS NULL THEN
            RAISE EXCEPTION 'Authenticated session required to create a project'
                USING ERRCODE = '42501';
        END IF;
        IF NEW.owner_user_id IS NOT NULL AND NEW.owner_user_id IS DISTINCT FROM auth.uid() THEN
            RAISE EXCEPTION 'Caller cannot assign initial project ownership to another user'
                USING ERRCODE = '42501';
        END IF;
        NEW.owner_user_id := auth.uid();
        RETURN NEW;
    END IF;

    IF TG_OP = 'UPDATE' THEN
        IF NEW.owner_user_id IS DISTINCT FROM OLD.owner_user_id THEN
            RAISE EXCEPTION 'Project owner_user_id is immutable and cannot be transferred via direct update'
                USING ERRCODE = '42501';
        END IF;
        IF NEW.created_at IS DISTINCT FROM OLD.created_at THEN
            RAISE EXCEPTION 'Project created_at timestamp is immutable'
                USING ERRCODE = '42501';
        END IF;
        NEW.updated_at := now();
        RETURN NEW;
    END IF;

    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION public.enforce_nexora_project_owner_bootstrap() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_nexora_projects_owner_bootstrap_before ON public.nexora_projects;
CREATE TRIGGER trg_nexora_projects_owner_bootstrap_before
    BEFORE INSERT OR UPDATE ON public.nexora_projects
    FOR EACH ROW
    EXECUTE FUNCTION public.enforce_nexora_project_owner_bootstrap();

-- 3. Atomically insert the initial owner membership row on project creation
--    Resolves the circular dependency between nexora_projects INSERT and nexora_project_members RLS.
CREATE OR REPLACE FUNCTION public.auto_bootstrap_nexora_project_owner_member()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
BEGIN
    INSERT INTO public.nexora_project_members (project_id, user_id, role)
    VALUES (NEW.id, NEW.owner_user_id, 'owner')
    ON CONFLICT (project_id, user_id) DO NOTHING;
    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION public.auto_bootstrap_nexora_project_owner_member() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_nexora_projects_owner_member_after ON public.nexora_projects;
CREATE TRIGGER trg_nexora_projects_owner_member_after
    AFTER INSERT ON public.nexora_projects
    FOR EACH ROW
    EXECUTE FUNCTION public.auto_bootstrap_nexora_project_owner_member();

-- 4. Transactional RPC helper for client project bootstrap (derives owner strictly from auth.uid())
CREATE OR REPLACE FUNCTION public.create_nexora_project(
    p_project_slug text,
    p_display_name text
)
RETURNS public.nexora_projects
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_slug text := btrim(COALESCE(p_project_slug, ''));
    v_name text := btrim(COALESCE(p_display_name, ''));
    v_created public.nexora_projects;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authenticated session required'
            USING ERRCODE = '42501';
    END IF;
    IF char_length(v_slug) < 1 OR char_length(v_slug) > 120 THEN
        RAISE EXCEPTION 'Project slug must be between 1 and 120 characters'
            USING ERRCODE = '22023';
    END IF;
    IF char_length(v_name) < 1 OR char_length(v_name) > 120 THEN
        RAISE EXCEPTION 'Project display_name must be between 1 and 120 characters'
            USING ERRCODE = '22023';
    END IF;

    INSERT INTO public.nexora_projects (project_slug, display_name, owner_user_id)
    VALUES (v_slug, v_name, v_uid)
    RETURNING * INTO v_created;

    INSERT INTO public.nexora_project_members (project_id, user_id, role)
    VALUES (v_created.id, v_uid, 'owner')
    ON CONFLICT (project_id, user_id) DO NOTHING;

    RETURN v_created;
END;
$$;

REVOKE ALL ON FUNCTION public.create_nexora_project(text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_nexora_project(text, text) TO authenticated;

-- 4b. Allow direct INSERT ... RETURNING * by the authenticated creator before AFTER INSERT trigger populates memberships,
--     without exposing projects to revoked past creators once project memberships exist.
CREATE OR REPLACE FUNCTION public.can_select_bootstrapping_nexora_project(
    target_project_id uuid,
    target_owner_user_id uuid
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
    SELECT auth.uid() IS NOT NULL
       AND target_project_id IS NOT NULL
       AND target_owner_user_id = auth.uid()
       AND NOT EXISTS (
           SELECT 1
           FROM public.nexora_project_members m
           WHERE m.project_id = target_project_id
       );
$$;

REVOKE ALL ON FUNCTION public.can_select_bootstrapping_nexora_project(uuid, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.can_select_bootstrapping_nexora_project(uuid, uuid) TO authenticated;

DROP POLICY IF EXISTS nexora_projects_select_member ON public.nexora_projects;
CREATE POLICY nexora_projects_select_member
    ON public.nexora_projects
    FOR SELECT TO authenticated
    USING (
        public.is_nexora_project_member(id)
        OR public.can_select_bootstrapping_nexora_project(id, owner_user_id)
    );

-- 5. Protect against accidental removal/demotion of the sole project owner (while allowing cascade delete)
CREATE OR REPLACE FUNCTION public.protect_last_nexora_project_owner()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_remaining_owners integer;
    v_project_exists boolean;
BEGIN
    IF OLD.role <> 'owner' THEN
        IF TG_OP = 'DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF;
    END IF;

    IF TG_OP = 'UPDATE' AND NEW.role = 'owner' AND NEW.project_id = OLD.project_id AND NEW.user_id = OLD.user_id THEN
        RETURN NEW;
    END IF;

    SELECT EXISTS (
        SELECT 1 FROM public.nexora_projects p WHERE p.id = OLD.project_id
    ) INTO v_project_exists;

    IF NOT v_project_exists THEN
        IF TG_OP = 'DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF;
    END IF;

    SELECT count(*) INTO v_remaining_owners
    FROM public.nexora_project_members m
    WHERE m.project_id = OLD.project_id
      AND m.role = 'owner'
      AND m.user_id <> OLD.user_id;

    IF v_remaining_owners < 1 THEN
        RAISE EXCEPTION 'Cannot remove or demote the sole owner of an active project'
            USING ERRCODE = '42501';
    END IF;

    IF TG_OP = 'DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF;
END;
$$;

REVOKE ALL ON FUNCTION public.protect_last_nexora_project_owner() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_nexora_members_protect_last_owner ON public.nexora_project_members;
CREATE TRIGGER trg_nexora_members_protect_last_owner
    BEFORE UPDATE OR DELETE ON public.nexora_project_members
    FOR EACH ROW
    EXECUTE FUNCTION public.protect_last_nexora_project_owner();

-- 6. Harden payment isolation & immutability triggers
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
       OR NEW.direction IS DISTINCT FROM OLD.direction
       OR NEW.amount IS DISTINCT FROM OLD.amount
       OR NEW.currency IS DISTINCT FROM OLD.currency
       OR NEW.sender IS DISTINCT FROM OLD.sender
       OR NEW.received_at IS DISTINCT FROM OLD.received_at
       OR NEW.idempotency_key IS DISTINCT FROM OLD.idempotency_key
       OR NEW.integrity_seal IS DISTINCT FROM OLD.integrity_seal
       OR NEW.created_by IS DISTINCT FROM OLD.created_by THEN
        RAISE EXCEPTION 'Immutable financial & integrity fields cannot be modified'
            USING ERRCODE = '42501';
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

DROP TRIGGER IF EXISTS trg_nexora_payments_immutability ON public.nexora_payments;
CREATE TRIGGER trg_nexora_payments_immutability
    BEFORE INSERT OR UPDATE ON public.nexora_payments
    FOR EACH ROW
    EXECUTE FUNCTION public.enforce_nexora_payment_immutability();

-- Guarantee membership rows exist for any pre-existing projects before 0004 was applied
INSERT INTO public.nexora_project_members (project_id, user_id, role)
SELECT p.id, p.owner_user_id, 'owner'
FROM public.nexora_projects p
ON CONFLICT (project_id, user_id) DO NOTHING;
