# smoke-tests

REST Assured smoke tests that run against the Docker Compose stack, with tokens from the imported Keycloak realm:

- `HealthSmokeTest`: `/actuator/health` on authz-service.
- `CreateTenantSmokeTest`: `POST /api/platform/tenants` (201 for the Platform Admin, 401 without a token, 403 without the role) and that `/v3/api-docs` lists the endpoint.
- `MeSmokeTest`: `GET /api/me` with real tenant user tokens (200 with the own tenant and ignored selectors, 403 for a Platform Admin token and for a disabled tenant with an unexpired token, 401 without a token) and that `/v3/api-docs` lists it.
- `DisableTenantSmokeTest`: `POST /api/platform/tenants/{tenantId}/disable` (204, repeat is 204, 404, 401, 403; a member of the disabled tenant can no longer log in while another tenant's admin still can).

Every new endpoint adds its smoke test here (see AGENTS.md). Story 6.3 adds the end-to-end flows and Story 1.7 the Playwright sign-in test.

The module is built only with the `smoke` Maven profile, so a plain `./mvnw verify` never needs a running stack. No variable has a default:

```bash
set -a; . deploy/.env; set +a   # PLATFORM_ADMIN_PASSWORD and AUTHZ_SERVICE_CLIENT_SECRET
SMOKE_BASE_URL=http://127.0.0.1:18081 SMOKE_KEYCLOAK_URL=http://127.0.0.1:18180 \
  ./mvnw -B -Psmoke -pl smoke-tests verify
```

In CI the smoke step also feeds SonarQube Cloud when the repository secret `SONAR_TOKEN` is set (see AGENTS.md for the one-time setup); without it the plain smoke run is used.
