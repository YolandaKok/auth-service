/**
 * Settings of the UI. In the container they come from `config.js`, written at start from the environment, so one image
 * runs everywhere; `npm run dev` has an empty `config.js` and falls back to the `VITE_*` values of `.env.development`.
 * A missing value fails at startup with its name, never silently.
 */
function required(runtimeValue: string | undefined, buildValue: string | undefined, name: string): string {
  const value = runtimeValue || buildValue;
  if (!value) {
    throw new Error(`Missing setting ${name}`);
  }
  return value;
}

export const config = {
  keycloakUrl: () => required(window.__APP_CONFIG__?.keycloakUrl, import.meta.env.VITE_KEYCLOAK_URL, 'KEYCLOAK_URL'),
  keycloakRealm: () =>
    required(window.__APP_CONFIG__?.keycloakRealm, import.meta.env.VITE_KEYCLOAK_REALM, 'KEYCLOAK_REALM'),
  keycloakClientId: () =>
    required(window.__APP_CONFIG__?.keycloakClientId, import.meta.env.VITE_KEYCLOAK_CLIENT_ID, 'KEYCLOAK_CLIENT_ID'),
};
