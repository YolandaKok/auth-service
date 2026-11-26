# Keycloak Organizations prototype (Story 1.1)

Throwaway stack and scripted checks for the Keycloak 26.8.2 Organizations assumptions behind AD-1 and AD-8. No application code lives here; Story 1.2 builds the real stack.

## Run

```bash
  docker compose -f deploy/prototype/docker-compose.yml up -d
  bash deploy/prototype/verify.sh      # polls readiness (up to ~3 min), prints one RESULT line per check
  docker compose -f deploy/prototype/docker-compose.yml down -v   # clean up
```

Host ports: Keycloak `18080`, Mailpit web/API `18025` (8081 is taken on this machine). Admin console login `admin` / `admin` (dev default). Override with `KC_URL` and `MAILPIT_URL`.

`verify.sh` creates fresh, uniquely named organizations and users on each run, so it can be repeated against the same stack. Results are PASS, FAIL (a demonstrated missing capability) or INCONCLUSIVE (setup or infrastructure error). The exit code is non-zero if any check is INCONCLUSIVE or did not run. A FAIL does not change the exit code.

The script relaxes `sslRequired` on the `master` realm through `kcadm.sh` inside the container, because the Admin API is otherwise refused over plain HTTP from the host. Dev only.

## Findings (Keycloak 26.8.2, run on 2026-11-26)

No assumption failed, so AD-1, AD-8 and the Deferred list are unchanged. The constraints below are for stories 1.4 to 1.6 and Epic 2.

| Check | Result | Finding |
| --- | --- | --- |
| Fixture: realm, Organizations enabled, client, mapper | PASS | The `organization` client scope with the Organization Membership mapper exists in every new realm. It is an optional scope, not a default one. |
| `claim.direct-grant`, `claim.auth-code` | PASS | With `scope=openid organization` the access token has `organization: ["<alias>"]`, naming exactly the user's organization. Direct grant and authorization-code login give identical claims. Without the scope the claim is absent, so every client (admin UI, Demo App) must request the `organization` scope, or have it as a default scope. |
| `claim.organization-id` | PASS | The mapper option `addOrganizationId=true` changes the claim shape from an array of aliases to an object `{"<alias>": {"id": "<org uuid>"}}`. Pick one shape in 1.6 and parse it strictly. The alias is the stable key by default. |
| `invite.new-user` | PASS | `POST /admin/realms/{realm}/organizations/{id}/members/invite-user` (form-encoded `email`, optional `firstName`, `lastName`) returns 204 and sends a mail. The link opens a registration form (works with `registrationAllowed=false`); after registering the user is a member of that organization only. `emailVerified` stays `false` after registration. |
| `invite.existing-user` | PASS | An existing realm user gets a link to a "Click here to proceed" page; following it joins the organization with no login. Possession of the link is therefore enough to join (link valid 12 hours). |
| `idp.domain-redirect-a` | PASS | Per-organization IdP works through the organization's domain entry: `domains[].identityProviderAlias` plus `autoRedirect=true`. An address on the domain is redirected (303) to `/broker/{alias}/login`, which redirects on to Google. The older IdP config keys `kc.org.domain` and `kc.org.broker.redirect.mode.email-matches` are not what drives redirect in 26.8.2. |
| `idp.domain-no-redirect-b` | PASS | An address on another organization's domain gets the password form and no IdP button, provided the IdP has `hideOnLogin=true`. Without it the IdP's button appears for every address. |
| `idp.auto-membership` | PASS | Linking an IdP to an organization defaults to `autoMembership=true`, so anyone who signs in through it joins the organization, which breaks "join only by invitation" (AD-8, AD-11). Set `PUT /organizations/{id}/identity-providers/{alias}` with `{"autoMembership":false,"membershipType":"UNMANAGED"}` (`MANAGED` requires auto-membership on). The real Google round trip was not exercised; with auto-membership off a Google sign-in by a non-member is expected to create a realm user with no organization and therefore no claim, which AD-1 denies. Confirm in Epic 2. |
| `multi.membership` | PASS | Keycloak lets the Admin API add one user to two organizations. `scope=organization` then yields no claim (so AD-1 denies), `organization:*` yields both, and `organization:<alias>` yields exactly one, so a one-organization claim does not prove single membership. |

### Constraints for stories 1.4 to 1.6

- Request the `organization` scope on every client and treat a missing claim as deny.
- Enforce one tenant in the service: only `KeycloakClient` adds members, and it refuses a user who already belongs to another organization; AD-11's user row (keyed by `sub`, with its tenant) must match the claim, otherwise deny.
- Create every organization-linked IdP with `autoMembership=false`, `membershipType=UNMANAGED`, `hideOnLogin=true`.
- Invitation links are bearer links; the service should not treat a join as proof of the invited person's identity beyond the email.
