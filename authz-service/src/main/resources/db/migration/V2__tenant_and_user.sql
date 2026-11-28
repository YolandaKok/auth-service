-- A tenant is one company; its Keycloak organization alias is the tenant id.
CREATE TABLE tenant (
    id                       uuid         PRIMARY KEY,
    name                     varchar(200) NOT NULL,
    keycloak_organization_id varchar(64)  NOT NULL UNIQUE,
    created_at               timestamptz  NOT NULL
);

CREATE UNIQUE INDEX uq_tenant_name_lower ON tenant (lower(name));

-- An application user is keyed by its Keycloak subject. The initial Tenant Admin is created with the tenant.
CREATE TABLE app_user (
    id           uuid         PRIMARY KEY,
    tenant_id    uuid         NOT NULL REFERENCES tenant (id),
    email        varchar(320) NOT NULL,
    tenant_admin boolean      NOT NULL DEFAULT false,
    created_at   timestamptz  NOT NULL,
    CONSTRAINT uq_app_user_email UNIQUE (email)
);

CREATE INDEX ix_app_user_tenant_id ON app_user (tenant_id);
