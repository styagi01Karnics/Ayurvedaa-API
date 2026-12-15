-- The UserRole enum is removed. SUPER_ADMIN becomes a platform flag; all other access is governed by tenant_role_id.
ALTER TABLE IF EXISTS public.auth_users
    ADD COLUMN IF NOT EXISTS platform_admin BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE public.auth_users
SET platform_admin = TRUE
WHERE role = 'SUPER_ADMIN';

ALTER TABLE IF EXISTS public.auth_users
    DROP COLUMN IF EXISTS role;
