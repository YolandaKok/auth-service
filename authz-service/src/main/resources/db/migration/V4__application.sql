-- An application is an app that relies on the authorization service (AD-16). It is platform-level data registered by the
-- Platform Admin, so it has no tenant_id. The key is lowercase and unique; the Keycloak client id is unique too.
CREATE TABLE application (
    id                 uuid         PRIMARY KEY,
    app_key            varchar(64)  NOT NULL UNIQUE,
    name               varchar(200) NOT NULL,
    keycloak_client_id varchar(255) NOT NULL UNIQUE,
    created_at         timestamptz  NOT NULL
);
