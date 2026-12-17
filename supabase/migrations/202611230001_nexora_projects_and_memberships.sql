-- NexOra — Migration 0001
-- Core project ownership, membership authorization, and server-managed reader installations.
-- NOTE: Does NOT embed secrets or create anonymous access policies.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS public.nexora_projects (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    project_slug text NOT NULL UNIQUE CHECK (char_length(trim(project_slug)) BETWEEN 1 AND 120),
    display_name text NOT NULL CHECK (char_length(trim(display_name)) BETWEEN 1 AND 120),
    owner_user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.nexora_project_members (
    project_id uuid NOT NULL REFERENCES public.nexora_projects(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    role text NOT NULL CHECK (role IN ('owner', 'reader', 'viewer')),
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (project_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_nexora_project_members_user_id
    ON public.nexora_project_members (user_id, project_id);

CREATE TABLE IF NOT EXISTS public.nexora_reader_installations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id uuid NOT NULL REFERENCES public.nexora_projects(id) ON DELETE CASCADE,
    device_id text NOT NULL CHECK (char_length(trim(device_id)) BETWEEN 1 AND 128),
    key_fingerprint text NOT NULL,
    revoked boolean NOT NULL DEFAULT false,
    last_seen_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (project_id, device_id)
);

CREATE OR REPLACE FUNCTION public.is_nexora_project_member(target_project_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT auth.uid() IS NOT NULL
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
SET search_path = public
AS $$
    SELECT auth.uid() IS NOT NULL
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
SET search_path = public
AS $$
    SELECT auth.uid() IS NOT NULL
       AND EXISTS (
           SELECT 1
           FROM public.nexora_project_members m
           WHERE m.project_id = target_project_id
             AND m.user_id = auth.uid()
             AND m.role = 'owner'
       );
$$;

ALTER TABLE public.nexora_projects ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.nexora_projects FORCE ROW LEVEL SECURITY;
ALTER TABLE public.nexora_project_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.nexora_project_members FORCE ROW LEVEL SECURITY;
ALTER TABLE public.nexora_reader_installations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.nexora_reader_installations FORCE ROW LEVEL SECURITY;

REVOKE ALL ON public.nexora_projects FROM PUBLIC, anon;
REVOKE ALL ON public.nexora_project_members FROM PUBLIC, anon;
REVOKE ALL ON public.nexora_reader_installations FROM PUBLIC, anon;

GRANT SELECT, INSERT, UPDATE, DELETE ON public.nexora_projects TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.nexora_project_members TO authenticated;
GRANT SELECT ON public.nexora_reader_installations TO authenticated;

DROP POLICY IF EXISTS nexora_projects_select_member ON public.nexora_projects;
CREATE POLICY nexora_projects_select_member
    ON public.nexora_projects
    FOR SELECT TO authenticated
    USING (public.is_nexora_project_member(id));

DROP POLICY IF EXISTS nexora_projects_insert_owner ON public.nexora_projects;
CREATE POLICY nexora_projects_insert_owner
    ON public.nexora_projects
    FOR INSERT TO authenticated
    WITH CHECK (auth.uid() IS NOT NULL AND owner_user_id = auth.uid());

DROP POLICY IF EXISTS nexora_projects_update_owner ON public.nexora_projects;
CREATE POLICY nexora_projects_update_owner
    ON public.nexora_projects
    FOR UPDATE TO authenticated
    USING (public.is_nexora_project_owner(id))
    WITH CHECK (public.is_nexora_project_owner(id));

DROP POLICY IF EXISTS nexora_projects_delete_owner ON public.nexora_projects;
CREATE POLICY nexora_projects_delete_owner
    ON public.nexora_projects
    FOR DELETE TO authenticated
    USING (public.is_nexora_project_owner(id));

DROP POLICY IF EXISTS nexora_members_select_member ON public.nexora_project_members;
CREATE POLICY nexora_members_select_member
    ON public.nexora_project_members
    FOR SELECT TO authenticated
    USING (user_id = auth.uid() OR public.is_nexora_project_owner(project_id));

DROP POLICY IF EXISTS nexora_members_manage_owner ON public.nexora_project_members;
CREATE POLICY nexora_members_manage_owner
    ON public.nexora_project_members
    FOR ALL TO authenticated
    USING (public.is_nexora_project_owner(project_id))
    WITH CHECK (public.is_nexora_project_owner(project_id));

DROP POLICY IF EXISTS nexora_installations_select_member ON public.nexora_reader_installations;
CREATE POLICY nexora_installations_select_member
    ON public.nexora_reader_installations
    FOR SELECT TO authenticated
    USING (public.is_nexora_project_member(project_id));
