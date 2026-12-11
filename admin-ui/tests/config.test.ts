import { afterEach, describe, expect, it, vi } from 'vitest';
import { config } from '../src/config';

describe('config', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
    delete window.__APP_CONFIG__;
  });

  it('reads the Keycloak settings from the runtime config', () => {
    window.__APP_CONFIG__ = { keycloakUrl: 'http://runtime.test', keycloakRealm: 'runtime-realm', keycloakClientId: 'runtime-ui' };

    expect(config.keycloakUrl()).toBe('http://runtime.test');
    expect(config.keycloakRealm()).toBe('runtime-realm');
    expect(config.keycloakClientId()).toBe('runtime-ui');
  });

  it('prefers the runtime config over the build environment', () => {
    vi.stubEnv('VITE_KEYCLOAK_URL', 'http://build.test');
    window.__APP_CONFIG__ = { keycloakUrl: 'http://runtime.test' };

    expect(config.keycloakUrl()).toBe('http://runtime.test');
  });

  it('falls back to the build environment when the runtime config is empty (npm run dev)', () => {
    vi.stubEnv('VITE_KEYCLOAK_URL', 'http://keycloak.test');
    vi.stubEnv('VITE_KEYCLOAK_REALM', 'realm');
    vi.stubEnv('VITE_KEYCLOAK_CLIENT_ID', 'admin-ui');
    window.__APP_CONFIG__ = {};

    expect(config.keycloakUrl()).toBe('http://keycloak.test');
    expect(config.keycloakRealm()).toBe('realm');
    expect(config.keycloakClientId()).toBe('admin-ui');
  });

  it('fails with the name of a missing setting instead of using a default', () => {
    vi.stubEnv('VITE_KEYCLOAK_URL', '');

    expect(() => config.keycloakUrl()).toThrow('Missing setting KEYCLOAK_URL');
  });
});
