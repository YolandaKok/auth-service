import { beforeEach, describe, expect, it, vi } from 'vitest';

const keycloak = vi.hoisted(() => {
  const instance = {
    token: 'access-token' as string | undefined,
    tokenParsed: { name: 'Dana Admin', email: 'dana@acme.test' } as Record<string, unknown> | undefined,
    init: vi.fn(async () => true),
    updateToken: vi.fn(async () => true),
    login: vi.fn(async () => {}),
    logout: vi.fn(async () => {}),
  };
  return { instance, constructor: vi.fn() };
});

vi.mock('keycloak-js', () => ({
  default: class {
    constructor(options: unknown) {
      keycloak.constructor(options);
      return keycloak.instance;
    }
  },
}));

vi.mock('../../../src/config', () => ({
  config: {
    keycloakUrl: () => 'http://keycloak.test',
    keycloakRealm: () => 'realm',
    keycloakClientId: () => 'admin-ui',
  },
}));

import { currentUserName, getAccessToken, initAuth, signOut } from '../../../src/features/auth/authClient';

describe('authClient', () => {
  beforeEach(async () => {
    vi.clearAllMocks();
    keycloak.instance.token = 'access-token';
    keycloak.instance.tokenParsed = { name: 'Dana Admin', email: 'dana@acme.test' };
    await initAuth();
  });

  it('redirects an unauthenticated visitor to sign-in with PKCE and the organization scope', () => {
    expect(keycloak.constructor).toHaveBeenCalledWith({
      url: 'http://keycloak.test',
      realm: 'realm',
      clientId: 'admin-ui',
    });
    expect(keycloak.instance.init).toHaveBeenCalledWith({
      onLoad: 'login-required',
      pkceMethod: 'S256',
      checkLoginIframe: false,
      scope: 'openid organization',
    });
  });

  it('refreshes the token before it expires and returns it', async () => {
    await expect(getAccessToken()).resolves.toBe('access-token');
    expect(keycloak.instance.updateToken).toHaveBeenCalledWith(30);
    expect(keycloak.instance.login).not.toHaveBeenCalled();
  });

  it('sends the user back to sign-in when the token cannot be refreshed', async () => {
    keycloak.instance.updateToken.mockRejectedValueOnce(new Error('expired'));

    await getAccessToken();

    expect(keycloak.instance.login).toHaveBeenCalledOnce();
  });

  it('names the user by the name claim, else the email, else nothing', () => {
    expect(currentUserName()).toBe('Dana Admin');
    keycloak.instance.tokenParsed = { email: 'dana@acme.test' };
    expect(currentUserName()).toBe('dana@acme.test');
    keycloak.instance.tokenParsed = undefined;
    expect(currentUserName()).toBe('');
  });

  it('signs out through Keycloak and returns to the UI', () => {
    signOut();

    expect(keycloak.instance.logout).toHaveBeenCalledWith({ redirectUri: window.location.origin });
  });

  it('has no token, no name and nothing to sign out of before sign-in', async () => {
    vi.resetModules();
    const fresh = await import('../../../src/features/auth/authClient');

    await expect(fresh.getAccessToken()).resolves.toBeUndefined();
    expect(fresh.currentUserName()).toBe('');
    expect(() => fresh.signOut()).not.toThrow();
  });
});
