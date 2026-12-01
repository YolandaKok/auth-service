# auth-service

A reference implementation of multi-tenant, role-based authorization. Keycloak 26.8.2 (Organizations) handles identity, one organization per tenant. `authz-service` (Spring Boot 4.2.0, Java 25, PostgreSQL 18) owns tenants, roles and permissions and answers what a user may do. A React admin UI is planned (`admin-ui/` is a placeholder for now).

| Module | What it is |
|--------|------------|
| `authz-service/` | The authorization service: REST API, Flyway migrations, Keycloak administration through `KeycloakClient` |
| `demo-app/` | A sample application that will enforce the permissions (skeleton for now) |
| `admin-ui/` | Placeholder for the React admin UI |
| `smoke-tests/` | REST Assured smoke tests that run against the running stack |
| `deploy/` | Docker Compose stack (PostgreSQL, Keycloak, authz-service, SonarQube), the Keycloak realm file and helper scripts |

## Prerequisites

- **Docker** (Docker Desktop or an engine with Compose v2). The stack and the integration tests (Testcontainers) need it.
- **Java 25** to build on the host. Maven comes from the wrapper (`./mvnw`, 3.9.9), so you do not install it.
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
| authz-service | http://127.0.0.1:18081 |
| Keycloak | http://127.0.0.1:18180 (tokens carry the issuer `http://localhost:18180/realms/authservice`) |
| PostgreSQL | 127.0.0.1:15432 |
| SonarQube (local) | http://127.0.0.1:19000 |

### Configuration

All configuration comes from environment variables, and no secret is committed. `deploy/.env.example` lists every variable: database users and passwords, the Keycloak bootstrap admin, `AUTHZ_SERVICE_CLIENT_SECRET` (the Admin API client of authz-service), `PLATFORM_ADMIN_PASSWORD` (the built-in Platform Admin user) and the SonarQube admin password. authz-service reads the `KEYCLOAK_*` settings and the resource-server issuer and key set URLs from its environment (see `authz-service/src/main/resources/application.properties`).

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
```

A tenant user (for example the first Tenant Admin, after changing the temporary password) gets a token the same way with `-d scope="openid organization"` and the user's own `username` and `password`. The `organization` scope is required: it puts the tenant in the token. Then ask who you are:

```bash
curl -s 127.0.0.1:18081/api/me -H "Authorization: Bearer $USER_TOKEN"   # tenant, subject and tenantAdmin
```

The tenant always comes from the token. Every `/api/**` path except `/api/platform/**` is tenant-scoped: a token with no organization, an unknown or disabled tenant, or a user that is not in that tenant gets a 403 problem detail, and any tenant or user id sent with the request is ignored.

Errors are RFC 9457 problem details.

## Smoke tests

With the stack running:

```bash
set -a; . deploy/.env; set +a
SMOKE_BASE_URL=http://127.0.0.1:18081 SMOKE_KEYCLOAK_URL=http://127.0.0.1:18180 \
  ./mvnw -B -Psmoke -pl smoke-tests verify
```

`PLATFORM_ADMIN_PASSWORD` and `AUTHZ_SERVICE_CLIENT_SECRET` come from `deploy/.env`; none of the smoke variables has a default. The `smoke` profile keeps these tests out of a plain `./mvnw verify`. See `smoke-tests/README.md`.

## Code quality

- **Local SonarQube:** with the stack up, run `bash deploy/sonarqube-bootstrap.sh` once, then `./mvnw -B -Psmoke verify sonar:sonar` (with the smoke variables above). The report is at http://127.0.0.1:19000/dashboard?id=auth-service. The exact commands, including the Docker build, are in `AGENTS.md`.
- **SonarQube Cloud in CI:** the `stack` job analyses every pull request and `main` when the repository secret `SONAR_TOKEN` and the variables `SONAR_ORGANIZATION` and `SONAR_PROJECT_KEY` are set. The quality gate is informational.

## Continuous integration

GitHub Actions (`.github/workflows/`) builds and tests the services, builds the admin UI placeholder, starts the Compose stack and runs the smoke tests on every pull request and on `main`.

## Contributing

Work happens on `feature/<story-key>` branches from `develop`, and pull requests go to `develop`. Commits follow conventional commits. `AGENTS.md` holds the architecture conventions, package rules and the commands for this repository.
