-- Keycloak keeps the passwords now (HE-195): the platform no longer stores any password hash.
-- The accounts keep their role and status; each person logs in with the identity Keycloak has
-- for the same email.
ALTER TABLE user_accounts DROP COLUMN password_hash;
