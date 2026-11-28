-- When an account was last deactivated (HE-36). Tokens issued before it stay refused after the
-- account is activated again. Null for an account that was never deactivated.
ALTER TABLE user_accounts ADD COLUMN deactivated_at TIMESTAMP WITH TIME ZONE;
