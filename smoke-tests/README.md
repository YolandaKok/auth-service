# smoke-tests

REST Assured smoke tests that run against the Docker Compose stack, with tokens from the imported Keycloak realm:

- `HealthSmokeTest`: `/actuator/health` on authz-service.
- `CreateTenantSmokeTest`: `POST /api/platform/tenants` (201 for the Platform Admin, 401 without a token, 403 without the role) and that `/v3/api-docs` lists the endpoint.
- `MeSmokeTest`: `GET /api/me` with real tenant user tokens (200 with the own tenant and ignored selectors, 403 for a Platform Admin token and for a disabled tenant with an unexpired token, 401 without a token) and that `/v3/api-docs` lists it.
- `RegisterApplicationSmokeTest`: `POST /api/platform/applications` (201, a duplicate key and a duplicate client id are 409, an uppercase key is 400, 401 without a token, 403 without the role) and that `/v3/api-docs` lists it.
- `EnableApplicationSmokeTest`: `PUT` and `DELETE /api/platform/tenants/{tenantId}/applications/{applicationKey}` (204 and safe to repeat, 404 for an unknown tenant or application, 401 without a token, 403 without the role) and that `/v3/api-docs` lists it.
- `AdminUiSmokeTest`: a real browser (Playwright for Java, Chromium) opens the admin UI, is sent to the Keycloak sign-in page, signs in as a new tenant's admin and sees the shell (sidebar, "Name · Tenant Admin", navigation, sign out); and a second test takes the first-login path with the temporary password (new password, first and last name).
- `DisableTenantSmokeTest`: `POST /api/platform/tenants/{tenantId}/disable` (204, repeat is 204, 404, 401, 403; a member of the disabled tenant can no longer log in while another tenant's admin still can).

Every new endpoint adds its smoke test here (see AGENTS.md). Story 6.3 adds the end-to-end flows.

The module is built only with the `smoke` Maven profile, so a plain `./mvnw verify` never needs a running stack. No variable has a default:

```bash
set -a; . deploy/.env; set +a   # PLATFORM_ADMIN_PASSWORD and AUTHZ_SERVICE_CLIENT_SECRET
SMOKE_BASE_URL=http://127.0.0.1:18081 SMOKE_KEYCLOAK_URL=http://127.0.0.1:18180 \
  SMOKE_UI_URL=http://localhost:18082 \
  ./mvnw -B -Psmoke -pl smoke-tests verify
```

The browser test needs Chromium. Install only that browser once with the library's own installer (no npm or `npx`; the version is `playwright.version` in the root `pom.xml`): `./mvnw -B -q -Psmoke -pl smoke-tests dependency:build-classpath -Dmdep.outputFile=/tmp/playwright-classpath.txt && java -cp "$(cat /tmp/playwright-classpath.txt)" com.microsoft.playwright.CLI install --with-deps chromium`, or let the library download all browsers on the first run. `SMOKE_UI_URL` must be `http://localhost:18082`: the Keycloak client and the token issuer use `localhost`. Run from a Docker build container, the browser cannot see the host's `localhost`; forward the ports (for example `socat` for 18081, 18082 and 18180) or run the suite on the host.

In CI the smoke step also feeds SonarQube Cloud when the repository secret `SONAR_TOKEN` is set (see AGENTS.md for the one-time setup); without it the plain smoke run is used.
