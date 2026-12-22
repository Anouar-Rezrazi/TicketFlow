-- step-10: a customer profile belongs to one Keycloak account (the "sub" claim of its access token).
-- Profiles created before this step have no account yet (NULL); several NULLs are allowed.
ALTER TABLE customers ADD COLUMN keycloak_id VARCHAR(64);
CREATE UNIQUE INDEX uq_customers_keycloak_id ON customers (keycloak_id);
