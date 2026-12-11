# admin-ui

The admin UI of auth-service: React 19, TypeScript, Vite, MUI 9 with the Warm Sunset theme (`src/theme/theme.ts`), Redux Toolkit with RTK Query. Story 1.7 delivers the shell: sign-in through Keycloak, a fixed sidebar (Teams, Users, Roles and hierarchy, Invitations), a top bar with "Name · Tenant Admin", and empty placeholder pages that later epics fill in.

## How it works

- **Sign-in:** `keycloak-js` redirects an unauthenticated visitor to Keycloak (authorization code with PKCE, scope `openid organization`, public client `auth-service-admin-ui`). The access token stays in memory; nothing is written to web storage or a cookie.
- **API calls:** only through RTK Query (`src/app/api.ts`), which adds `Authorization: Bearer <token>` and never a tenant or user id. The server takes the tenant from the token. `GET /api/me` shows the signed-in user and tenant.
- **One origin:** the browser calls `/api` on the UI's own origin. In Compose, nginx (`nginx.conf`) proxies it to authz-service; the Vite dev server does the same, so authz-service needs no CORS settings.
- **Shared components** (`src/components`): `PageSkeleton` (loading), `ErrorAlert` (inline error with Retry, `role="alert"`) and `AppDialog` (traps focus and returns it to the trigger).

## Run it

With the stack (the UI is a Compose service): `docker compose -f deploy/docker-compose.yml up -d --build --wait`, then open http://localhost:18082. The root `README.md` explains how to create a tenant and sign in.

For development (hot reload), with the rest of the stack running:

```bash
cd admin-ui
npm ci --ignore-scripts
npm run dev        # http://localhost:5173, proxies /api to http://127.0.0.1:18081 (override with AUTHZ_SERVICE_URL)
```

`.env.development` holds the dev values of `VITE_KEYCLOAK_URL`, `VITE_KEYCLOAK_REALM` and `VITE_KEYCLOAK_CLIENT_ID`; only the dev server uses them. The image holds no such value: at start it reads `KEYCLOAK_URL`, `KEYCLOAK_REALM` and `KEYCLOAK_CLIENT_ID` from the container environment (set in `deploy/docker-compose.yml`) and `docker/40-write-config.sh` writes them into `config.js`, which `index.html` loads and `src/config.ts` reads (the container exits naming a missing variable; nginx serves `config.js` with `Cache-Control: no-store`). One image therefore runs in every environment. `public/config.js` is an empty placeholder so the dev server does not return HTML for that script. Use `localhost`, not `127.0.0.1`: tokens are issued for `http://localhost:18180`, and the Keycloak client allows only the `localhost` origins `http://localhost:18082` and `http://localhost:5173`.

## Build and test

Tests are in `tests/`, outside `src/`, with the same folder structure as `src/` (for example `src/components/ErrorAlert.tsx` is tested by `tests/components/ErrorAlert.test.tsx`).

```bash
npm ci --ignore-scripts   # exactly the locked versions; dependency lifecycle scripts never run
npm test                  # Vitest and Testing Library
npm run test:coverage     # the same with coverage; writes coverage/lcov.info for SonarQube
npm run build             # type-check, then production build into dist/
```

`package-lock.json` is committed; keep it current with `npm install --package-lock-only --ignore-scripts` whenever dependencies change. CI runs `npm ci --ignore-scripts`, `npm run build` and `npm test`. SonarQube analyses `src` and `tests` as its own project, `auth-service-admin-ui`, through `pom.xml` (standalone, no parent and not a module of the root pom; add it as a Maven project in the IDE if you want it there) and reads `coverage/lcov.info`: `npm run test:coverage`, then `./mvnw -B -f admin-ui/pom.xml sonar:sonar` from the repository root (see `AGENTS.md`).
