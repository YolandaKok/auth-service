-- Which registered applications a tenant may use (FR-17, AD-16). A row means enabled; disabling removes only this row,
-- so the roles, assignments and permissions that later stories keep per tenant and application are not touched.
CREATE TABLE tenant_application (
    tenant_id      uuid        NOT NULL REFERENCES tenant (id),
    application_id uuid        NOT NULL REFERENCES application (id),
    created_at     timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, application_id)
);

CREATE INDEX ix_tenant_application_application_id ON tenant_application (application_id);
