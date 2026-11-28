-- A disabled tenant keeps its data; its users can no longer authenticate.
ALTER TABLE tenant ADD COLUMN disabled_at timestamptz;
