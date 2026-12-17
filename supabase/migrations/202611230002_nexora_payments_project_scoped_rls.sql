-- NexOra — Migration 0002
-- Project-scoped payment ledger table WITHOUT raw SMS body columns.
-- Enforces project-scoped uniqueness (project_id, method, trx), immutable financial facts,
-- non-reassignable project_id, and strict membership RLS.

CREATE TABLE IF NOT EXISTS public.nexora_payments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id uuid NOT NULL REFERENCES public.nexora_projects(id) ON DELETE RESTRICT,
    trx text NOT NULL CHECK (char_length(trim(trx)) BETWEEN 1 AND 64),
    method text NOT NULL CHECK (char_length(trim(method)) BETWEEN 1 AND 32),
    direction text NOT NULL DEFAULT 'CREDIT' CHECK (direction IN ('CREDIT')),
    amount numeric(14, 2) NOT NULL CHECK (amount > 0 AND amount <= 100000000),
    currency text NOT NULL DEFAULT 'BDT' CHECK (char_length(trim(currency)) BETWEEN 3 AND 8),
    sender text CHECK (sender IS NULL OR char_length(sender) <= 128),
    received_at bigint NOT NULL CHECK (received_at > 0),
    time_display text CHECK (time_display IS NULL OR char_length(time_display) <= 64),
    fee numeric(12, 2) CHECK (fee IS NULL OR fee >= 0),
    balance numeric(14, 2) CHECK (balance IS NULL OR balance >= 0),
    source_device_id text CHECK (source_device_id IS NULL OR char_length(source_device_id) <= 128),
    idempotency_key text NOT NULL CHECK (char_length(trim(idempotency_key)) BETWEEN 1 AND 128),
    integrity_seal text NOT NULL CHECK (char_length(trim(integrity_seal)) BETWEEN 16 AND 128),
    category text NOT NULL DEFAULT 'MONEY_RECEIVED' CHECK (char_length(trim(category)) BETWEEN 1 AND 48),
    used boolean NOT NULL DEFAULT false,
    used_by text CHECK (used_by IS NULL OR char_length(used_by) <= 128),
    created_by uuid NOT NULL DEFAULT auth.uid(),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    -- Scope uniqueness strictly per project + provider + trx to avoid cross-project collision
    CONSTRAINT uq_nexora_payments_project_method_trx UNIQUE (project_id, method, trx),
    CONSTRAINT uq_nexora_payments_project_idempotency UNIQUE (project_id, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_nexora_payments_project_received_at
    ON public.nexora_payments (project_id, received_at DESC);

CREATE INDEX IF NOT EXISTS idx_nexora_payments_project_used
    ON public.nexora_payments (project_id, used, received_at DESC);

-- Prevent project reassignment or financial tampering once a payment record exists.
CREATE OR REPLACE FUNCTION public.enforce_nexora_payment_immutability()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.project_id IS DISTINCT FROM OLD.project_id THEN
        RAISE EXCEPTION 'Cross-project reassignment of payment records is prohibited'
            USING ERRCODE = '42501';
    END IF;
    IF NEW.trx IS DISTINCT FROM OLD.trx
       OR NEW.method IS DISTINCT FROM OLD.method
       OR NEW.amount IS DISTINCT FROM OLD.amount
       OR NEW.received_at IS DISTINCT FROM OLD.received_at
       OR NEW.idempotency_key IS DISTINCT FROM OLD.idempotency_key THEN
        RAISE EXCEPTION 'Immutable financial fields (trx, method, amount, received_at, idempotency_key) cannot be modified'
            USING ERRCODE = '42501';
    END IF;
    IF OLD.used = true AND NEW.used = false THEN
        RAISE EXCEPTION 'Payment consumption state cannot revert from used=true to used=false'
            USING ERRCODE = '42501';
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_nexora_payments_immutability ON public.nexora_payments;
CREATE TRIGGER trg_nexora_payments_immutability
    BEFORE UPDATE ON public.nexora_payments
    FOR EACH ROW
    EXECUTE FUNCTION public.enforce_nexora_payment_immutability();

ALTER TABLE public.nexora_payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.nexora_payments FORCE ROW LEVEL SECURITY;

REVOKE ALL ON public.nexora_payments FROM PUBLIC, anon;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.nexora_payments TO authenticated;

DROP POLICY IF EXISTS nexora_payments_select_member ON public.nexora_payments;
CREATE POLICY nexora_payments_select_member
    ON public.nexora_payments
    FOR SELECT TO authenticated
    USING (public.is_nexora_project_member(project_id));

DROP POLICY IF EXISTS nexora_payments_insert_writer ON public.nexora_payments;
CREATE POLICY nexora_payments_insert_writer
    ON public.nexora_payments
    FOR INSERT TO authenticated
    WITH CHECK (
        public.can_write_nexora_project(project_id)
        AND used = false
        AND created_by = auth.uid()
    );

DROP POLICY IF EXISTS nexora_payments_update_writer ON public.nexora_payments;
CREATE POLICY nexora_payments_update_writer
    ON public.nexora_payments
    FOR UPDATE TO authenticated
    USING (public.can_write_nexora_project(project_id))
    WITH CHECK (public.can_write_nexora_project(project_id));

DROP POLICY IF EXISTS nexora_payments_delete_owner_only ON public.nexora_payments;
CREATE POLICY nexora_payments_delete_owner_only
    ON public.nexora_payments
    FOR DELETE TO authenticated
    USING (public.is_nexora_project_owner(project_id));
