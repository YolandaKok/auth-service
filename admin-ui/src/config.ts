/** Build-time settings of the UI. A missing value fails at startup with its name, never silently. */
function required(name: keyof ImportMetaEnv): string {
  const value = import.meta.env[name];
  if (!value) {
    throw new Error(`Missing build setting ${name}`);
  }
  return value;
}

export const config = {
  keycloakUrl: () => required('VITE_KEYCLOAK_URL'),
  keycloakRealm: () => required('VITE_KEYCLOAK_REALM'),
  keycloakClientId: () => required('VITE_KEYCLOAK_CLIENT_ID'),
};
