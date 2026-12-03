import { afterEach, describe, expect, it, vi } from 'vitest';
import { config } from '../src/config';

describe('config', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it('reads the Keycloak settings from the build environment', () => {
    vi.stubEnv('VITE_KEYCLOAK_URL', 'http://keycloak.test');
    vi.stubEnv('VITE_KEYCLOAK_REALM', 'realm');
    vi.stubEnv('VITE_KEYCLOAK_CLIENT_ID', 'admin-ui');

    expect(config.keycloakUrl()).toBe('http://keycloak.test');
    expect(config.keycloakRealm()).toBe('realm');
    expect(config.keycloakClientId()).toBe('admin-ui');
  });

  it('fails with the name of a missing setting instead of using a default', () => {
    vi.stubEnv('VITE_KEYCLOAK_URL', '');

    expect(() => config.keycloakUrl()).toThrow('Missing build setting VITE_KEYCLOAK_URL');
  });
});
