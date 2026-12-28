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

All configuration comes from environment variables, and no secret is committed. `deploy/.env.example` lists every variable: database users and passwords, the Keycloak bootstrap admin, `AUTHZ_SERVICE_CLIENT_SECRET` (the Admin API client of authz-service), `PLATFORM_ADMIN_PASSWORD` (the built-in Platform Admin user) and the SonarQube admin password. The admin UI image holds no environment-specific value: it reads the public Keycloak URL, realm and client id from its container environment at start (`KEYCLOAK_URL`, `KEYCLOAK_REALM`, `KEYCLOAK_CLIENT_ID`, set in `deploy/docker-compose.yml`; the container exits naming a missing one), so the same image runs locally, in development and later environments. Only `npm run dev` uses the `VITE_*` values of `admin-ui/.env.development`. authz-service reads the `KEYCLOAK_*` settings and the resource-server issuer and key set URLs from its environment (see `authz-service/src/main/resources/application.properties`). The imported realm takes the admin UI's public URL from two optional variables of the Keycloak container, `ADMIN_UI_URL` (default `http://localhost:18082`) and `ADMIN_UI_DEV_URL` (the Vite dev server, default `http://localhost:5173`): they fill the admin UI client's redirect URIs, web origins and post-logout URIs. Locally nothing has to be set. In a deployed environment set both to the environment's public URL (the second only so that no `localhost` remains); a placeholder without a default whose variable is missing makes the realm import fail, so Keycloak does not start with a wrong URI. A third optional variable, `AUTH_SERVICE_API_ENABLED` (default `true`), switches the `auth-service-api` client off when set to `false`: that public client has the password grant that the smoke tests and the `curl` examples use, so a deployed environment sets it to `false` and gets no password grant at all.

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

### A Platform Admin token in a deployed environment

A deployed environment switches the password-grant client `auth-service-api` off (`AUTH_SERVICE_API_ENABLED=false`), so the
`curl -d grant_type=password` above does not work there. The Platform Admin signs in with the client `auth-service-ops`
instead: authorization code with PKCE (S256), no password grant, and redirects only to the local machine (`localhost` or
`127.0.0.1`). The realm of every environment has it; locally it works the same against `http://localhost:18180`.

```bash
BASE=https://<the environment's hostname>             # locally: http://localhost:18180
REDIRECT=http://localhost:8765/callback               # nothing listens there; the browser only shows the address
VERIFIER=$(openssl rand -base64 48 | tr -d '=+/\n' | cut -c1-64)
CHALLENGE=$(printf %s "$VERIFIER" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '=')
echo "$BASE/realms/authservice/protocol/openid-connect/auth?client_id=auth-service-ops&redirect_uri=$REDIRECT&response_type=code&scope=openid&code_challenge=$CHALLENGE&code_challenge_method=S256"
```

Open the printed address and sign in as `platform-admin` (in AWS the password is the secret
`auth-service/<environment>/platform-admin-password`). The browser then tries to open `http://localhost:8765/callback?...&code=...`
and says it cannot connect; copy the value of `code` from the address bar and exchange it quickly (the code lives for about a
minute):

```bash
TOKEN=$(curl -s -d grant_type=authorization_code -d client_id=auth-service-ops --data-urlencode "redirect_uri=$REDIRECT" \
  -d code='<the code>' -d code_verifier="$VERIFIER" "$BASE/realms/authservice/protocol/openid-connect/token" | jq -r .access_token)
curl -s -H "Authorization: Bearer $TOKEN" "$BASE/api/platform/tenants"
```

A request without S256, a code with another verifier and a redirect to any other address are refused.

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
The `Release` workflow (`release.yml`) is started by hand, runs the same checks without SonarQube on the commit to release and publishes the images (see Releases).
The `Deploy to development` workflow (`deploy-dev.yml`) runs on every push to `develop` and builds, deploys and checks that commit (see AWS environment).

## Environment configuration

The images are the same in every environment; the environment supplies the values when a container starts, so nothing environment-specific is baked into an image or committed.

| Kind | Examples | Where it lives |
|------|----------|----------------|
| Non-secret setting | `KEYCLOAK_URL`, `KEYCLOAK_REALM`, `KEYCLOAK_CLIENT_ID` of the admin UI; the `KEYCLOAK_*` and issuer settings of authz-service | Local: `deploy/docker-compose.yml`. Development and later: one Terraform variables file per environment (`dev`, `uat`, `prod`) that becomes the container environment (Stories 8.2 and 8.3) |
| Secret | database passwords, `AUTHZ_SERVICE_CLIENT_SECRET`, `PLATFORM_ADMIN_PASSWORD` | Local: `deploy/.env` (gitignored, from `deploy/.env.example`). Cloud: AWS Secrets Manager read by the container, never the repository or a GitHub variable |

Only the local environment exists today. The deploy workflow of Story 8.3 should use one GitHub Environment per target (`development`, `uat`, `production`), each with its own variables, its own AWS role and, for production, a manual approval. Two things differ per environment and must be prepared before uat or production: the Keycloak realm file `deploy/keycloak/authservice-realm.json` lists only `localhost` redirect URIs and web origins for the admin UI client, so each environment needs its own realm or client with its own URLs; and `admin-ui/nginx.conf` proxies `/api` to a fixed upstream `authz-service:8080`, which works in Compose but must become configurable, or be replaced by a load balancer route, in the cloud.

## Releases

**One manual run does the whole release.** In GitHub open Actions, choose the `Release` workflow, and run it on the `develop` branch with one of three bumps. The next version is worked out from the highest `vMAJOR.MINOR.PATCH` tag (with no tag yet, `minor` gives `v0.1.0` and `major` gives `v1.0.0`).

- **`minor` or `major`:** releases the current tip of `develop`. The workflow cuts the branch `release/MAJOR.MINOR` from it and releases `vMAJOR.MINOR.0` (`v1.3.0`, or `v2.0.0` for a major).
- **`patch`:** a fix for an already released version. Merge the fix into `develop` by pull request as usual, then run the workflow with `patch`, put the commits to include in `commits` (commit ids separated by spaces or commas, in order; for a merged pull request use the id of its merge commit) and, if it is not the highest release line, the branch in `branch` (for example `release/1.2`). The workflow cherry-picks exactly those commits onto the release branch and releases the next patch (`v1.2.1`). Nothing else from `develop` goes into a patch; a commit that does not apply cleanly stops the run and the message names it.

The workflow then runs the backend, frontend and smoke-test checks on exactly the commit it will release. Only if all pass does it build the four images, create the release branch (or fast-forward it for a patch), push the images and create the GitHub release with generated notes that lists them; creating the release creates the tag `vX.Y.Z`, so a release that did not finish has no tag. Each image is also scanned for known vulnerabilities (Trivy); the result is in the run summary and never blocks the release. A published version is final: the workflow refuses to publish a version whose GitHub release exists. If only the publishing job failed, use "Re-run failed jobs" on the same run (a patch keeps its temporary `release-candidate/<run>` branch until the run succeeds, so the commit is still there; delete a leftover one by hand if you abandon the run); otherwise start a new run (when a major or minor run already cut its branch but never tagged it, delete that `release/X.Y` branch first, the run says so).

**Branches.** Work lands in `develop` (pull requests from `feature/<story-key>` branches). `release/MAJOR.MINOR` branches are created and moved only by the workflow, never by hand. After a release of the highest line (a major, a minor, or a patch of it), merge its release branch into `main` by pull request, so `main` holds the last released code; a patch of an older line is not merged into `main`. Nobody pushes to `main` or `develop`. Deployments choose an image version, not a branch.

**Images.** `ghcr.io/<owner>/auth-service-authz-service`, `ghcr.io/<owner>/auth-service-admin-ui`, `ghcr.io/<owner>/auth-service-demo-app` and `ghcr.io/<owner>/auth-service-keycloak` (Keycloak with the realm and the Warm Sunset theme inside, `deploy/keycloak/Dockerfile`, for environments that cannot mount files; owner in lower case), each tagged with the version (`1.2.0`) and the full commit SHA. There is no `latest` tag. Every image is multi-platform (`linux/amd64` and `linux/arm64`), so the same tag runs on Intel and AMD machines, on Apple Silicon and on AWS Graviton; Docker picks the right one. The compilation runs on the runner's own CPU, and only the small runtime layer is built for the other platform. The three are separate images and one release publishes all three with the same version. They are built again from the released commit (the smoke tests use the `amd64` build of the runner), so they are not byte-identical to the images the smoke tests built through Compose; deploying a published version and checking it is Story 8.3. The `admin-ui` image takes `KEYCLOAK_URL`, `KEYCLOAK_REALM` and `KEYCLOAK_CLIENT_ID` from its environment at start.

**One-time GitHub setup.** After the first release, set each of the four packages to **Public** (the package page, Package settings, Change visibility); this cannot be done from the workflow, and a private package needs registry credentials wherever it is pulled. If a package with the same name already exists, add this repository under Manage Actions access with the Write role. The workflow uses only the repository `GITHUB_TOKEN` (`contents: write` in the jobs that create or delete branches and the release, `packages: write` in the publishing job alone); no secret has to be created. Optionally add a ruleset that protects the branches `release/*` and the tags `v*` so people cannot change them, and let GitHub Actions bypass it, because the workflow creates them. The Dockerfiles set `org.opencontainers.image.source`, which links each package to this repository.

## AWS environment

The infrastructure of the AWS development environment is Terraform in its own private repository, `YolandaKok/auth-service-infra` (state in an encrypted S3 bucket in `eu-central-1`, secrets in AWS Secrets Manager under `auth-service/<environment>/<name>`, no secret or AWS key in GitHub). Its README has the bootstrap, apply, destroy, the list of secrets (generated by Terraform, and the ones created by hand such as the Google OAuth and SMTP credentials) and the cost. The deploy workflow stays here: it signs in to AWS through GitHub OIDC with the role `auth-service-<environment>-deploy` that the infra repository creates, so one GitHub Environment per target (`dev` first) needs the variables listed below. To work on both repositories from one folder, clone the infra repository next to this one and link it with `ln -s ../auth-service-infra infra && echo /infra >> .git/info/exclude` (both are local; nothing is committed).

### Deploying to the development environment

`deploy-dev.yml` (Story 8.4) runs on every push to `develop`, and by hand for any branch, tag or commit (Actions, `Deploy to development`, Run workflow, input `ref`; a ref that does not exist stops the run).

1. **Checks.** The backend, frontend and Compose smoke-test jobs of the pull-request workflow (without SonarQube) run on the exact commit. If one fails, nothing is published or deployed. The authenticated smoke suite runs here, against the Compose stack, and not against AWS: the password grant is off in a deployed environment, `/admin/*` is not routed and the secrets stay in AWS.
2. **Images.** `ghcr.io/<owner>/auth-service-{keycloak,authz-service,admin-ui}` are built for `linux/amd64` and `linux/arm64` and pushed tagged with the full commit SHA only, never `latest`. (`demo-app` is not an ECS service and is not deployed.)
3. **Deploy.** The `deploy` job assumes the role `auth-service-<environment>-deploy` through GitHub OIDC (no AWS key or secret in GitHub). For each service, in the order Keycloak, authz-service, admin-ui, `.github/scripts/deploy-ecs.sh` copies the latest task definition revision of the family, changes only the image of the container named like the service (never the `db-init` init container), registers it, updates the service and waits until it is stable. A rollout that ECS rolled back (circuit breaker) or that never becomes healthy fails the run; the summary shows service, rollout state and reason (`.github/scripts/ecs-report.sh`).
4. **Public checks.** `.github/scripts/deployed-checks.sh` runs three checks without credentials against `DEPLOY_URL`: the admin UI answers 200, the Keycloak OIDC discovery of realm `authservice` answers and its `issuer` is `<DEPLOY_URL>/realms/authservice`, and `/api/me` without a token answers 401. A failed check is named with the expected and the actual value. The summary shows the commit, the URL and the result.

**Several merges in a row.** The workflow has one concurrency group and never cancels a running deploy; GitHub keeps one waiting run and replaces it by a newer one, so the newest commit is the one left running. A manual run that waits for its reviewer holds the group meanwhile.

**GitHub Environments** (Settings, Environments), both with the variables `AWS_ROLE_ARN` (the `deploy_role_arn` output of the infrastructure foundation), `AWS_REGION`, `ECS_CLUSTER` (for example `auth-service-dev`) and `DEPLOY_URL` (for example `https://auth-service-demo.click`), and no secrets:

| Environment | Used by | Reviewer | Deployment branches |
|-------------|---------|----------|---------------------|
| `dev` | push to `develop` | none | `develop` only |
| `dev-manual` | manual run of any ref | you | any |

The role trusts exactly these two Environments of this repository (`foundation` of `auth-service-infra`, applied by hand).

**Image retention.** Every merge adds three versions to ghcr.io, and nothing removes them. Cleanup is deferred on purpose: the environment may run any recent SHA, a release image is also tagged with its commit, and a wrong deletion costs more than the storage of public images. When the list grows, delete untagged and old SHA-only versions by hand or with a scheduled workflow that keeps the newest N and every version tagged `vX.Y.Z`.

Not run in CI and left to the first real run: the Environments, a merge to `develop`, a manual run, and a deliberately broken image to see the rollback in the summary.

## Contributing

Work happens on `feature/<story-key>` branches from `develop`, and pull requests go to `develop`. Commits follow conventional commits. `AGENTS.md` holds the architecture conventions, package rules and the commands for this repository.
