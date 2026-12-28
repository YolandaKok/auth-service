<!-- bmad:context -->
<!-- Verified 2026-11-26 against 87e39d6. Managed by bmad-project-context; edits inside this block are replaced on refresh. Keep anything you want preserved outside the markers. -->

## auth-service

Reference implementation of multi-tenant role-based authorization on Keycloak 26.8.2 (Organizations), Spring Boot 4.2.0 and Spring Security, with a React/Redux admin UI. Planning (PRD, architecture spine AD-1..AD-16, UX spines, epics, stories, `sprint-status.yaml`) lives in `_bmad-output/`, which is gitignored and local only.

## Policy

- Never push to `develop` or `main`; work on `feature/<story-key>` branches from `develop` and open PRs to `develop`.
- Use conventional commits (`feat:`, `fix:`, `chore:`).
- Reply to the user in Greek; write code, comments, docs and commit messages in English.
- Never modify `_bmad/` or `.claude/skills/` (BMad tooling).
- Never commit secrets; configuration comes from environment variables. Never log tokens, log tenant ID and subject instead.

## Where things are

- Build contract: `_bmad-output/planning-artifacts/architecture/architecture-auth-service-2026-11-26/ARCHITECTURE-SPINE.md`; stories in `_bmad-output/implementation-artifacts/<N-M-slug>.md`, status in `sprint-status.yaml`.
- Keycloak prototype and its findings: `deploy/prototype/README.md`.

## Backend Rules

## Running and verifying

- Java 25 is required; Maven 3.9.9 comes from the wrapper. Build and test: `./mvnw verify` at the root (the authz-service test uses Testcontainers, so Docker must be running).
- This machine has Java 17, so build inside Docker instead: `docker run --rm -v "$PWD":/w -v /var/run/docker.sock:/var/run/docker.sock -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal -w /w eclipse-temurin:25-jdk ./mvnw -B verify` (add `-v authsvc-m2:/root/.m2` to cache dependencies). Without the host override, Testcontainers cannot reach Ryuk on Docker Desktop.
- Smoke tests (need the product stack running): `set -a; . deploy/.env; set +a; SMOKE_BASE_URL=http://127.0.0.1:18081 SMOKE_KEYCLOAK_URL=http://127.0.0.1:18180 SMOKE_UI_URL=http://localhost:18082 ./mvnw -B -Psmoke -pl smoke-tests verify` (`PLATFORM_ADMIN_PASSWORD` and `AUTHZ_SERVICE_CLIENT_SECRET` come from `deploy/.env`; none of the smoke variables has a default). From the Docker build pass `-e PLATFORM_ADMIN_PASSWORD -e AUTHZ_SERVICE_CLIENT_SECRET -e SMOKE_KEYCLOAK_URL=http://host.docker.internal:18180`; the browser test needs the UI, Keycloak and authz-service reachable as `localhost` (see `smoke-tests/README.md`). The `smoke` profile keeps them out of the default build. The browser smoke test (`AdminUiSmokeTest`, Playwright for Java, Chromium) needs Chromium once: `./mvnw -B -q -Psmoke -pl smoke-tests dependency:build-classpath -Dmdep.outputFile=/tmp/playwright-classpath.txt && java -cp "$(cat /tmp/playwright-classpath.txt)" com.microsoft.playwright.CLI install --with-deps chromium` (the library's own installer, so no npm or `npx`; or let the library download browsers on first run); `SMOKE_UI_URL` must be `http://localhost:18082`, never `127.0.0.1`. CI runs the same on every pull request and on `main` (`.github/workflows/`).
- API documentation: Swagger UI at `http://127.0.0.1:18081/swagger-ui.html` and the OpenAPI description at `/v3/api-docs` (both public, no token). Keycloak's public URL is fixed to `http://localhost:18180` in Compose, so the issuer of every token is `http://localhost:18180/realms/authservice`; authz-service reads the key set from `keycloak:8080`.
- Local SonarQube analysis (stack up first): `bash deploy/sonarqube-bootstrap.sh` once (changes the admin password to `SONARQUBE_ADMIN_PASSWORD` from `deploy/.env` and stores `SONAR_TOKEN` there; rerun anytime). The admin UI is its own SonarQube project (`auth-service-admin-ui`, separate from `auth-service`; TypeScript in `admin-ui/src`, tests in `admin-ui/tests`; `admin-ui/pom.xml` is a standalone pom with only the Sonar settings: no parent and not a module of the root pom, so the Java build and its analysis never see the UI). Analyse it separately: `(cd admin-ui && npm ci --ignore-scripts && npm run test:coverage)` (writes `admin-ui/coverage/lcov.info`; needs Node.js, also for the scanner), then `set -a; . deploy/.env; set +a; ./mvnw -B -f admin-ui/pom.xml sonar:sonar` (report at `http://127.0.0.1:19000/dashboard?id=auth-service-admin-ui`; from the Docker build add `-e SONAR_TOKEN` and `-Dsonar.host.url=http://host.docker.internal:19000`). The Java modules: `set -a; . deploy/.env; set +a; SMOKE_BASE_URL=http://127.0.0.1:18081 SMOKE_KEYCLOAK_URL=http://127.0.0.1:18180 SMOKE_UI_URL=http://localhost:18082 ./mvnw -B -Psmoke verify sonar:sonar`. From the Docker build add `-e SONAR_TOKEN -e SMOKE_BASE_URL=http://host.docker.internal:18081 -e SMOKE_KEYCLOAK_URL=http://host.docker.internal:18180 -e PLATFORM_ADMIN_PASSWORD -e AUTHZ_SERVICE_CLIENT_SECRET` to the `docker run` and `-Dsonar.host.url=http://host.docker.internal:19000 -Psmoke verify sonar:sonar` to the Maven command. The report is at `http://127.0.0.1:19000/dashboard?id=auth-service`. SonarQube is not a CI gate, but `./mvnw verify` fails when line coverage of `authz-service` or `demo-app` drops below 60% (JaCoCo; `*Application` classes excluded). Add tests, never lower the limit.
- SonarQube Cloud analysis in CI (informational, the quality gate does not fail the build): the `backend` job of both workflows runs `./mvnw -B verify` (blocking) and then, as a separate non-blocking step, `./mvnw -B sonar:sonar` against `https://sonarcloud.io` when the repository secret `SONAR_TOKEN` is set; the `smoke-tests` job only starts Compose and runs the smoke tests (`./mvnw -B -Psmoke -pl smoke-tests verify`), with no Sonar step. The token is passed as `-Dsonar.token`: the `SONAR_TOKEN` environment variable alone was rejected by SonarQube Cloud (`Not authorized or organization not found`). One-time setup in SonarQube Cloud: import the repository, turn Automatic Analysis off, create a token, then add the secret `SONAR_TOKEN` and the repository variables `SONAR_ORGANIZATION` and `SONAR_PROJECT_KEY` in GitHub. The UI is analysed by a non-blocking step in the `frontend` job (after `npm run test:coverage`), only when the repository variable `SONAR_UI_PROJECT_KEY` is also set: create a second project for the same repository in SonarQube Cloud (Automatic Analysis off), then add that key as the variable `SONAR_UI_PROJECT_KEY`. Local analysis above is unchanged.
- Releases: one manual run of `.github/workflows/release.yml` on `develop` does a release; the inputs are the bump (`major`, `minor` or `patch`), for a patch the `commits` of `develop` to cherry-pick and optionally the `branch`. Major and minor cut `release/MAJOR.MINOR` from `develop` and release `vMAJOR.MINOR.0`; a patch cherry-picks onto an existing release branch (`.github/scripts/next-release.sh`, `prepare-patch.sh`, self-test `test-release-scripts.sh`). The checks run on the exact commit, then the images `ghcr.io/<owner>/auth-service-{authz-service,admin-ui,demo-app}` are pushed tagged with the version and the commit SHA (never `latest`), as multi-platform images (`linux/amd64` and `linux/arm64`; the Dockerfiles run their build stage with `--platform=$BUILDPLATFORM`), and the GitHub release creates the tag. Release branches are created only by the workflow; after a release of the highest line the release branch is merged into `main` by pull request. Jobs that write: `prepare` (patch candidate branch), `publish` and `cleanup`; every action is pinned and only `GITHUB_TOKEN` is used. The `release.yml` check jobs repeat those of `pull-request.yml` (without Sonar): change them together. Details and the one-time GitHub setup are in the root `README.md`.
- AWS environment: the Terraform lives in the separate private repository `YolandaKok/auth-service-infra` (cloned next to this one; a local `infra` symlink in `.git/info/exclude` points to it). Secrets are in AWS Secrets Manager as `auth-service/<environment>/<name>`; GitHub holds no secret and no AWS key; the application is deployed from here by `.github/workflows/deploy-dev.yml` (Story 8.4) on every push to `develop` and by hand for any ref: checks (including the Compose smoke suite, which is never run against AWS), the three images `ghcr.io/<owner>/auth-service-{keycloak,authz-service,admin-ui}` tagged with the full commit SHA only, then the `deploy` job (Environment `dev`, or `dev-manual` with a reviewer for a manual run) assumes `auth-service-<environment>-deploy` through GitHub OIDC (Environment variables `AWS_ROLE_ARN`, `AWS_REGION`, `ECS_CLUSTER`, `DEPLOY_URL`; no secret), runs `.github/scripts/deploy-ecs.sh` (new revision of each family with only the service container's image swapped, services in the order keycloak, authz-service, admin-ui, waited until stable, a circuit-breaker rollback fails the run) and `.github/scripts/deployed-checks.sh` (three public checks). Script self-test: `.github/scripts/test-deploy-scripts.sh`; the check jobs repeat those of `pull-request.yml` and `release.yml`: change them together. Old SHA images are not cleaned up (documented in `README.md`). Never edit the Terraform from this repository's branches; work in the infra repository on its own `feature/` branch.
- Admin UI (`admin-ui/`, Compose service on `http://localhost:18082`): `cd admin-ui && npm ci --ignore-scripts && npm test && npm run build`; dev server `npm run dev` on `http://localhost:5173`. Sign-in is the Keycloak public client `auth-service-admin-ui` (PKCE, scope `organization`); the image reads `KEYCLOAK_URL`, `KEYCLOAK_REALM` and `KEYCLOAK_CLIENT_ID` from its environment at start (`admin-ui/docker/40-write-config.sh`), never from build arguments; the UI and nginx proxy `/api` to authz-service on the same origin, so authz-service has no CORS configuration. Always open the UI and Keycloak as `localhost` (the issuer and the client's redirect URIs use it). A new tenant admin signs in with the temporary password, then Keycloak asks for a new password and the first and last name.
- Keycloak realm `authservice` is imported by Compose from `deploy/keycloak/authservice-realm.json`. The admin UI client's URLs are `${ADMIN_UI_URL:http://localhost:18082}` and `${ADMIN_UI_DEV_URL:http://localhost:5173}` placeholders (default syntax verified on 26.8.2); a deployed environment sets both to its public URL and sets `AUTH_SERVICE_API_ENABLED=false` (the password-grant client of the smoke tests is then disabled; verified: token request gives 401). The Platform Admin of a deployed environment gets a token from the client `auth-service-ops` (authorization code with PKCE S256, loopback redirects only, no password grant; steps in `README.md`, verified against a real Keycloak: right verifier 200, wrong verifier 400, plain PKCE and other redirects refused). Get a Platform Admin token with `curl -s -d grant_type=password -d client_id=auth-service-api -d username=platform-admin --data-urlencode "password=$PLATFORM_ADMIN_PASSWORD" 127.0.0.1:18180/realms/authservice/protocol/openid-connect/token` (the password is in `deploy/.env`).
- Keycloak prototype: `docker compose -f deploy/prototype/docker-compose.yml up -d`, then `bash deploy/prototype/verify.sh`, then `... down -v`. Host ports 18080 and 18025, because 8081 is taken by other containers here.
- Product stack: `cp deploy/.env.example deploy/.env` (gitignored; compose refuses to start without it), then `docker compose -f deploy/docker-compose.yml up -d --build --wait`, check `curl -s 127.0.0.1:18081/actuator/health`, and `... down -v` to stop. Host ports (loopback): Postgres 15432, Keycloak 18180, authz-service 18081, SonarQube 19000.

## Conventions that differ from defaults

- The tenant comes only from the verified JWT organization claim; no endpoint accepts a tenant or user ID that selects the acting tenant. Unresolvable tenant means deny.
- Tenant resolution: `TenantContextFilter` (in `config`, after bearer authentication) resolves every `/api/**` request except `/api/platform/**` through `TenantContextResolver` into the request-scoped `TenantContext` (in `service`) and denies with a 403 problem detail when the token does not resolve to an active tenant and a known user. Tenant-scoped repository queries read the tenant with `:#{@tenantContext.requireTenantId()}` in `@Query` (see `AppUserRepository.findCurrentTenantUser`); a request without a resolved tenant fails. Tenant Admin-only endpoints use `@PreAuthorize("hasRole('tenant-admin')")`, and the authority comes from the `tenant_admin` flag in the database, never from the token.
- An application is usable by a tenant only while a `tenant_application` row exists. Code that accepts roles or permissions of an application must check `TenantApplicationRepository.existsForCurrentTenant(applicationId)` first; disabling an application removes only that row and never the tenant's stored roles, assignments or permissions.
- Only repositories apply `tenant_id` filters, taking the tenant from `TenantContext`. Never filter by tenant in services or controllers.
- Only authz-service talks to Keycloak administration, through the `KeycloakClient` interface. Never call the Admin API from elsewhere.
- Effective permissions come from the one function in `HierarchyService`. Never recompute them elsewhere, and the UI never computes permissions.
- Schema changes only through Flyway migrations. Errors are RFC 9457 problem details.
- Every tenant-scoped API needs an automated cross-tenant negative test.
- Every new endpoint gets a REST Assured smoke test in `smoke-tests/` that runs against the Compose stack (the happy path plus 401 and 403, using tokens from the imported Keycloak realm), in the same story that adds the endpoint.
- Every new endpoint is documented through Swagger: the generated OpenAPI description (springdoc-openapi, with Swagger UI) lists it with a summary, its request and response schemas and its problem-detail error responses, in the same story that adds the endpoint.
- The root `README.md` always says how to build and run the application (prerequisites, build and test commands, how to start the stack, ports, required configuration and environment variables, how to run the smoke tests). Any change that alters one of these (a command, a port, a variable, a dependency, a module, a profile, a Compose service) updates `README.md` in the same story; create it if it is missing. Keep it consistent with the commands in this file.

## Known pitfalls

- Keycloak emits the `organization` claim only when the `organization` scope is requested explicitly, and as an array of aliases.
- Keycloak allows one user in several organizations, and linking an IdP defaults to `autoMembership=true`. The service must enforce one tenant and set auto-membership off.
- Keycloak 26.8.2 returns 401 "Expected audience not available in the token" from the Admin API unless the calling client has the `kc-admin-api` client scope as a default scope. Realm import substitutes `${ENV_VAR}` placeholders but does not fail when one is unset, so Compose guards the variables with `${VAR:?}`.
- Disabling a Keycloak organization does not stop its members from getting tokens (verified on 26.8.2). Disabling a tenant therefore also disables each member user (members listed by `KeycloakClient.memberIds`, not from `app_user`) through `KeycloakClient.disableUser`.
- Keycloak imports `deploy/keycloak/authservice-realm.json` only into an empty database: a change to the realm file (a client, the login theme) reaches an existing stack only after `docker compose ... down -v`. The Warm Sunset login theme is `deploy/keycloak/themes/warm-sunset/login/` (parent `keycloak.v2`, CSS and message overrides only), mounted by Compose; keep colors, shapes and type in step with DESIGN.md. Page ids that the CSS keys on (`body[data-page-id]`) are `login-login`, `login-login-username` and `login-login-password` for sign-in.
- Invitation links are single-use; "Action expired" after clicking means it was already consumed.

<!-- /bmad:context -->

## Spring Boot conventions

- No hardcoded configuration values (URLs, realms, client IDs, timeouts, limits, feature flags). Define each in `application.properties` and inject it through `@Validated` `@ConfigurationProperties` classes (or `@Value` for a single value), so a missing or invalid value fails at startup. Environment-specific values use `${ENV_VAR:default}`; secrets use `${ENV_VAR}` with no default. Keycloak realm, client and admin properties are bound and read only in the `keycloak` package; the one exception is the resource server issuer URI and key set URI in Spring's own `spring.security.oauth2.resourceserver.jwt.issuer-uri` and `jwk-set-uri`.
- In `authz-service`, use the packages named in the architecture spine: `web`, `service`, `repository`, `model` (JPA entities) and `keycloak`, plus `config`, `dto`, `mapper` (MapStruct mappers) and `exception`. Each package has one job, and a class lives only in the package that owns its kind:
  - `web` holds REST controllers and nothing else: no configuration, no exception handler, no filter, no helper.
  - `config` holds everything that configures the application: Spring `@Configuration` classes, the security configuration with its `AuthenticationEntryPoint` and `AccessDeniedHandler`, the OpenAPI configuration and the request-logging filter. The one exception is the Keycloak connection properties, which stay in `keycloak` as the Spring Boot conventions above require.
  - `dto` holds every request, response and other data transfer object (records), and nothing else.
  - `exception` holds every custom exception class (domain exceptions and the exceptions thrown by the `keycloak` package) and the global exception handler with the problem-detail helpers it uses; never put an exception beside the code that throws it.
  - Controllers call services, services call repositories, and only repositories touch the database. Do not create `controller` or `entity` packages. Do not create `package-info.java` files. `demo-app` never has a `keycloak` package.
- Use Lombok for constructors: a class whose constructor only assigns its `final` fields (services, controllers, components with injected dependencies) has no hand-written constructor and carries `@AllArgsConstructor`, which Spring uses as its single constructor. Add Lombok only for that and `@AllArgsConstructor`-style boilerplate; entities keep explicit constructors when they set more than their arguments (for example a creation timestamp), and records stay records. `lombok.config` marks generated code so coverage ignores it, and the Lombok version comes from the Spring Boot BOM. Existing classes move to Lombok when they are next changed.
- Never return a JPA entity from a controller or accept one as a request body. Controllers take and return DTOs, and MapStruct mappers (`@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)`) in the `mapper` package convert between entities and DTOs. Do not write mapping code by hand. Request DTOs never carry a tenant ID, and mappers ignore the entity's `tenantId`, which the repository sets from `TenantContext`.
- CSRF protection is disabled only because the API authenticates solely by a bearer token in the `Authorization` header: no cookie, session, form login, basic authentication, or token in the URL or form body (`StatelessSecurityEndToEndTest` proves it). Never add cookie-based authentication, `formLogin`, `httpBasic`, `rememberMe`, `oauth2Login` or session state to authz-service without re-enabling CSRF protection first. The admin UI keeps its access token in memory and sends it in the `Authorization` header, never in a cookie.
- Handle errors in one `@RestControllerAdvice` global exception handler that extends `ResponseEntityExceptionHandler` and returns RFC 9457 `ProblemDetail` responses. The security `AuthenticationEntryPoint` and `AccessDeniedHandler` also write `ProblemDetail`, so 401 and 403 responses (including an unresolvable tenant) have the same shape. Controllers do not catch exceptions or build error responses themselves. `detail` never contains exception messages or stack traces, and never reveals that a resource exists in another tenant.
- Avoid the N+1 query problem: every repository method that returns entities whose associations will be read declares them with `@EntityGraph` (for example `@EntityGraph(attributePaths = {"parent", "permissions"})`), so they load in the same query. Never loop over a lazy association to trigger one query per row, and do not fix it with `FetchType.EAGER` on the mapping.
- Custom exceptions take the input that failed and put it in their message (the tenant id, name, organization id, alias or email, never a secret, token or password), for example `Tenant <id> not found`, never a generic sentence. The response `detail` stays a fixed sentence.
- Repeated URI path parts in a client (for example the Keycloak Admin API `/admin/realms/{realm}/organizations`) are `private static final String` constants, composed from each other (`ORGANIZATION = ORGANIZATIONS + "/{id}"`); never repeat the literal.
- Repository lookups that may find nothing return `Optional`. Services resolve them with `orElseThrow(...)` using a domain exception that the global handler maps, and never call `Optional.get()` or return `null`.
- Log every HTTP request and response at `DEBUG` level (method, path without query string, status, duration, tenant ID and subject) through a single filter (`RequestLoggingFilter`) that wraps the Spring Security filter chain, so 401 and 403 answers are logged too, and reads tenant and subject from `TenantContext` after the chain returns; log them as `anonymous` when they are not resolved. The level is set in `application.properties`. Never log headers, cookies, tokens, query strings or request and response bodies.

## Frontend Rules

* **Dependencies:** commit `package-lock.json` and install with `npm ci --ignore-scripts` (CI and docs), never plain `npm install`; this locks resolved versions and keeps dependency lifecycle scripts from running. Update the lockfile with `npm install --package-lock-only --ignore-scripts` when `package.json` changes.

This file provides architectural rules, coding standards, and conventions for AI coding agents working on this React repository.

## 1. Tech Stack & Core Libraries
* **Framework:** React (Functional Components, Hooks, TypeScript)
* **UI Library:** Material UI (MUI v5/v6) with Emotion (`@emotion/react`, `@emotion/styled`)
* **Routing:** React Router (`react-router-dom` v6+)
* **State Management:** Redux Toolkit (`@reduxjs/toolkit`, `react-redux`)

## 2. Project Structure
Maintain a feature-based folder architecture:
```text
src/
├── app/                 # Redux store setup, root reducer, typed hooks (useAppDispatch, useAppSelector)
├── components/          # Shared, reusable UI components (buttons, modals, layout wrappers)
├── features/            # Feature-specific modules (slices, API calls, feature components)
│   └── [featureName]/
│       ├── components/  # Components specific to this feature
│       ├── [feature]Slice.ts
│       └── [feature]Types.ts
├── hooks/               # Custom global React hooks
├── layouts/             # Page layouts (MainLayout, AuthLayout)
├── pages/               # Route-level page components
├── routes/              # Router configuration and protected route guards
├── theme/               # MUI theme configuration, palette, typography, component overrides
└── utils/               # Helper functions, constants, formatters
```

Tests never live in `src/`. They go in `admin-ui/tests/`, in the same folder structure as `src/` (like `src/test/java` mirrors `src/main/java`): `src/components/ErrorAlert.tsx` is tested by `tests/components/ErrorAlert.test.tsx`. Test setup is `tests/setup.ts`; Vitest runs `tests/**/*.test.{ts,tsx}`.

## 3. Material UI (MUI) Guidelines
* **Styling Approach:** Use the `sx` prop for one-off component styles and `styled()` from `@mui/material/styles` for reusable styled components. Do not use legacy `makeStyles` or raw `.css` files.
* **Theme Usage:** Always reference theme tokens (e.g., `theme.palette.primary.main`, `spacing(2)`) instead of hardcoded hex colors or pixel values.
* **Responsiveness:** Use MUI's `Box`, `Stack`, and `Grid2` components along with theme breakpoint helpers (`sx={{ p: { xs: 2, md: 4 } }}`).
* **Icons:** Import icons individually using tree-shakeable paths (e.g., `import AddIcon from '@mui/icons-material/Add'`) rather than barrel imports.

## 4. Redux Toolkit (State Management)
* **Typed Hooks:** Always use the pre-typed `useAppDispatch` and `useAppSelector` hooks from `src/app/hooks.ts`. Never use plain `useDispatch` or `useSelector`.
* **Slices:** Use `createSlice` for synchronous state updates. Keep state normalized and minimal.
* **Async Logic:** Use `createAsyncThunk` or RTK Query for API calls. Handle `pending`, `fulfilled`, and `rejected` states cleanly inside `extraReducers`.
* **Selectors:** Co-locate memoized selectors (`createSelector`) inside the respective slice file when deriving data.

## 5. React Router Conventions
* **Route Definitions:** Define routes centrally in `src/routes/` using `createBrowserRouter`.
* **Code Splitting:** Use `React.lazy()` and `<Suspense>` for route-level page components to optimize bundle size.
* **Navigation:** Use the `<Link>` component (combined with MUI's `Link` or `Button` via the `component` prop) for internal navigation. Use `useNavigate` only for programmatic redirects (e.g., after form submission).
* **Route Guards:** Wrap authenticated routes in a dedicated `<ProtectedRoute>` layout component rather than checking auth inside every page.

## 6. Component & TypeScript Standards
* **Strict Typing:** Avoid `any`. Define explicit `interface` or `type` definitions for all component props, Redux state, and API payloads.
* **Component Design:** Keep components small and focused on a single responsibility. Extract complex business logic into custom hooks or Redux thunks.
* **Naming Conventions:**
    * Components & Pages: `PascalCase` (e.g., `UserProfileCard.tsx`)
    * Hooks & Utilities: `camelCase` (e.g., `useAuthStatus.ts`)
    * Redux Slices: `camelCase` ending in `Slice` (e.g., `authSlice.ts`)

## 7. Do's and Don'ts for Agents
* **DO** check existing components in `src/components/` and theme overrides in `src/theme/` before creating new UI primitives.
* **DO** handle loading and error states visually using MUI `<CircularProgress>`, `<Skeleton>`, or `<Alert>` components.
* **DON'T** mutate Redux state outside of `createSlice` or `createReducer` (which use Immer under the hood).
* **DON'T** use inline `style={{}}` attributes when MUI's `sx` prop is available.
* **DON'T** fetch data directly inside `useEffect` if it belongs in global Redux state or RTK Query.