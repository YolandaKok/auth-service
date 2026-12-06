# auth-service

A reference implementation of multi-tenant, role-based authorization. Keycloak 26.8.2 (Organizations) handles identity, one organization per tenant. `authz-service` (Spring Boot 4.2.0, Java 25, PostgreSQL 18) owns tenants, roles and permissions and answers what a user may do. The React admin UI (`admin-ui/`) is where a Tenant Admin signs in; for now it is a themed shell with placeholder pages.

| Module | What it is |
|--------|------------|
| `authz-service/` | The authorization service: REST API, Flyway migrations, Keycloak administration through `KeycloakClient` |
| `demo-app/` | A sample application that will enforce the permissions (skeleton for now) |
| `admin-ui/` | The React admin UI (Vite, TypeScript, MUI, Redux Toolkit): sign-in through Keycloak and the Tenant Admin shell |
| `smoke-tests/` | REST Assured smoke tests that run against the running stack |
| `deploy/` | Docker Compose stack (PostgreSQL, Keycloak, authz-service, admin-ui, SonarQube), the Keycloak realm file and helper scripts |

## Prerequisites

- **Docker** (Docker Desktop or an engine with Compose v2). The stack and the integration tests (Testcontainers) need it.
- **Java 25** to build on the host. Maven comes from the wrapper (`./mvnw`, 3.9.9), so you do not install it.
- **Node.js 24 or newer** only to work on the admin UI outside Docker (the Compose stack builds it in a container).
- **No Java 25 on the machine?** Build inside Docker instead, as shown below.

## Build and test

```bash
./mvnw -B verify
```

This compiles every module, runs the unit and integration tests (Testcontainers starts PostgreSQL 18 and Keycloak, so Docker must be running) and enforces the coverage rule: line coverage of `authz-service` and `demo-app` must stay at or above 60%.

Without Java 25 on the host:

```bash
docker run --rm -v "$PWD":/w -v authsvc-m2:/root/.m2 \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  -w /w eclipse-temurin:25-jdk ./mvnw -B verify
```

`TESTCONTAINERS_HOST_OVERRIDE` lets Testcontainers reach its helper container on Docker Desktop. The `authsvc-m2` volume caches Maven dependencies.

The admin UI has its own build and tests (see `admin-ui/README.md`):

```bash
cd admin-ui
npm ci --ignore-scripts   # installs exactly the locked versions, never runs dependency scripts
npm test                  # Vitest
npm run build             # type-check and production build
```

## Run the stack

```bash
cp deploy/.env.example deploy/.env       # then replace every value; the file is gitignored
docker compose -f deploy/docker-compose.yml up -d --build --wait
curl -s 127.0.0.1:18081/actuator/health  # {"status":"UP", ...}
docker compose -f deploy/docker-compose.yml down -v   # stop and remove the data
```

Compose refuses to start if `deploy/.env` is missing or a variable is empty. On start it imports the Keycloak realm `authservice` from `deploy/keycloak/authservice-realm.json`.

| Service | Address (loopback only) |
|---------|-------------------------|
| admin UI | http://localhost:18082 (nginx; proxies `/api` to authz-service) |
| authz-service | http://127.0.0.1:18081 |
| Keycloak | http://127.0.0.1:18180 (tokens carry the issuer `http://localhost:18180/realms/authservice`) |
| PostgreSQL | 127.0.0.1:15432 |
| SonarQube (local) | http://127.0.0.1:19000 |

### Configuration

All configuration comes from environment variables, and no secret is committed. `deploy/.env.example` lists every variable: database users and passwords, the Keycloak bootstrap admin, `AUTHZ_SERVICE_CLIENT_SECRET` (the Admin API client of authz-service), `PLATFORM_ADMIN_PASSWORD` (the built-in Platform Admin user) and the SonarQube admin password. The admin UI image takes the public Keycloak URL, realm and client id as build arguments (`VITE_KEYCLOAK_URL`, `VITE_KEYCLOAK_REALM`, `VITE_KEYCLOAK_CLIENT_ID`, set in `deploy/docker-compose.yml`). authz-service reads the `KEYCLOAK_*` settings and the resource-server issuer and key set URLs from its environment (see `authz-service/src/main/resources/application.properties`).

Every request is logged at DEBUG with method, path (no query string), status, duration, tenant id and subject (`anonymous` when unresolved), never tokens or bodies. It is on by default; set `LOGGING_LEVEL_IO_GITHUB_YOLANDAKOK_AUTHSERVICE_AUTHZ_CONFIG_REQUESTLOGGINGFILTER=INFO` to silence it.

## Use the API

Swagger UI: http://127.0.0.1:18081/swagger-ui.html. The OpenAPI description is at `/v3/api-docs`. Both are public, and every endpoint is listed with its request, response and problem-detail errors.

Get a Platform Admin token, then create and disable a tenant:

```bash
set -a; . deploy/.env; set +a
TOKEN=$(curl -s -d grant_type=password -d client_id=auth-service-api -d username=platform-admin \
  --data-urlencode "password=$PLATFORM_ADMIN_PASSWORD" \
  127.0.0.1:18180/realms/authservice/protocol/openid-connect/token | jq -r .access_token)

# Create a tenant with its first Tenant Admin (the temporary password is returned once)
curl -s -X POST 127.0.0.1:18081/api/platform/tenants -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"name":"Acme","adminEmail":"admin@acme.test"}'

# Disable a tenant: nobody in it can log in any more
curl -s -X POST 127.0.0.1:18081/api/platform/tenants/<tenant-id>/disable -H "Authorization: Bearer $TOKEN"

# Register an application that relies on the service: a lowercase key, a name and the Keycloak client id
curl -s -X POST 127.0.0.1:18081/api/platform/applications -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"key":"billing","name":"Billing","clientId":"billing-client"}'
```

Registering an application only records it (a duplicate key or client id is a 409); the Keycloak client itself must exist in the realm, which for now means the realm import.

A tenant may use only the applications enabled for it. Enable or disable one (both are safe to repeat; disabling removes only the enablement, never what the tenant stored for it):

```bash
curl -s -X PUT 127.0.0.1:18081/api/platform/tenants/<tenant-id>/applications/billing -H "Authorization: Bearer $TOKEN"
curl -s -X DELETE 127.0.0.1:18081/api/platform/tenants/<tenant-id>/applications/billing -H "Authorization: Bearer $TOKEN"
```

The stories that add roles and permissions check `TenantApplicationRepository.existsForCurrentTenant` before accepting an application's roles or permissions.

A tenant user (for example the first Tenant Admin, after changing the temporary password) gets a token the same way with `-d scope="openid organization"` and the user's own `username` and `password`. The `organization` scope is required: it puts the tenant in the token. Then ask who you are:

```bash
curl -s 127.0.0.1:18081/api/me -H "Authorization: Bearer $USER_TOKEN"   # tenant, subject and tenantAdmin
```

The tenant always comes from the token. Every `/api/**` path except `/api/platform/**` is tenant-scoped: a token with no organization, an unknown or disabled tenant, or a user that is not in that tenant gets a 403 problem detail, and any tenant or user id sent with the request is ignored.

Errors are RFC 9457 problem details.

## Sign in to the admin UI

1. Start the stack (above) and create a tenant as the Platform Admin (the API is the only way to create one):

   ```bash
   set -a; . deploy/.env; set +a
   TOKEN=$(curl -s -d grant_type=password -d client_id=auth-service-api -d username=platform-admin \
     --data-urlencode "password=$PLATFORM_ADMIN_PASSWORD" \
     127.0.0.1:18180/realms/authservice/protocol/openid-connect/token | python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])')
   curl -s -X POST 127.0.0.1:18081/api/platform/tenants -H "Authorization: Bearer $TOKEN" \
     -H 'Content-Type: application/json' -d '{"name":"Acme","adminEmail":"dana@acme.test"}'
   ```

   The response contains the tenant's first Tenant Admin email and a `temporaryPassword`, shown once.
2. Open **http://localhost:18082** (use `localhost`, not `127.0.0.1`: tokens are issued for `http://localhost:18180` and the Keycloak client accepts only the `localhost` origins; with `127.0.0.1` Keycloak answers "Invalid parameter: redirect_uri"). You are redirected to the Keycloak sign-in page (the Warm Sunset login theme).
3. Enter the admin email and press Sign In, then enter the temporary password. Keycloak asks you to set a new password and to fill in your first and last name; after that you land in the shell, with your tenant name in the sidebar and "First Last · Tenant Admin" in the top bar.

The Platform Admin cannot use the UI, because it belongs to no tenant: its token gets a 403 on `/api/me` and the shell shows an error with Retry and Sign out.

### Login theme

The sign-in pages use the Warm Sunset Keycloak theme in `deploy/keycloak/themes/warm-sunset/login/` (the stock `keycloak.v2` pages with the DESIGN.md palette, shapes and type; CSS and message overrides only). Compose mounts it into Keycloak and the realm file sets it as the realm's login theme, so a fresh stack shows it. Keycloak imports the realm only into an empty database, so an existing stack needs `docker compose -f deploy/docker-compose.yml down -v` and a new `up`, or Realm settings, Themes, Login theme, `warm-sunset` in the Keycloak admin console (http://localhost:18180, user `admin`, password `KC_BOOTSTRAP_ADMIN_PASSWORD` from `deploy/.env`). Edits to the theme files show on a browser refresh (development mode, no rebuild). The "Sign in with Google" button is Keycloak's own identity provider button: it appears when the realm has a Google identity provider (configured per tenant in Story 2.3) and is styled by the theme.

## Smoke tests

With the stack running:

```bash
set -a; . deploy/.env; set +a
SMOKE_BASE_URL=http://127.0.0.1:18081 SMOKE_KEYCLOAK_URL=http://127.0.0.1:18180 \
  SMOKE_UI_URL=http://localhost:18082 ./mvnw -B -Psmoke -pl smoke-tests verify
```

The suite includes a browser test (Playwright for Java) that signs in to the admin UI through Keycloak, so it needs Chromium. The first run downloads the browsers; or install only Chromium once with the library's own installer, as CI does: `./mvnw -B -q -Psmoke -pl smoke-tests dependency:build-classpath -Dmdep.outputFile=/tmp/playwright-classpath.txt && java -cp "$(cat /tmp/playwright-classpath.txt)" com.microsoft.playwright.CLI install --with-deps chromium`. `SMOKE_UI_URL` must use `localhost`, not `127.0.0.1`.

`PLATFORM_ADMIN_PASSWORD` and `AUTHZ_SERVICE_CLIENT_SECRET` come from `deploy/.env`; none of the smoke variables has a default. The `smoke` profile keeps these tests out of a plain `./mvnw verify`. See `smoke-tests/README.md`.

## Code quality

- **Local SonarQube:** with the stack up, run `bash deploy/sonarqube-bootstrap.sh` once, then `./mvnw -B -Psmoke verify sonar:sonar` (with the smoke variables above) for the Java modules. The admin UI is a separate SonarQube project, `auth-service-admin-ui`: run `npm run test:coverage` in `admin-ui`, then `./mvnw -B -f admin-ui/pom.xml sonar:sonar`. The report is at http://127.0.0.1:19000/dashboard?id=auth-service. The exact commands, including the Docker build, are in `AGENTS.md`.
- **SonarQube Cloud in CI:** the `backend` job (Java modules) and the `frontend` job (UI, after its coverage run) analyse every pull request and `main`, after their tests, when the repository secret `SONAR_TOKEN` and the variables `SONAR_ORGANIZATION` and `SONAR_PROJECT_KEY` are set, and the admin UI as its own project when `SONAR_UI_PROJECT_KEY` is set too. The quality gate is informational.

## Continuous integration

GitHub Actions (`.github/workflows/`) builds and tests the services, builds and tests the admin UI, starts the Compose stack and runs the smoke tests on every pull request and on `main`.

## Contributing

Work happens on `feature/<story-key>` branches from `develop`, and pull requests go to `develop`. Commits follow conventional commits. `AGENTS.md` holds the architecture conventions, package rules and the commands for this repository.
