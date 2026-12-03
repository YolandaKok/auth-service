import Keycloak from 'keycloak-js';
import { config } from '../../config';

/** The sign-in session. The access token lives in memory inside keycloak-js, never in web storage or a cookie. */
let keycloak: Keycloak | undefined;

/** Redirects to Keycloak when nobody is signed in (authorization code with PKCE); resolves once signed in. */
export async function initAuth(): Promise<void> {
  keycloak = new Keycloak({
    url: config.keycloakUrl(),
    realm: config.keycloakRealm(),
    clientId: config.keycloakClientId(),
  });
  await keycloak.init({
    onLoad: 'login-required',
    pkceMethod: 'S256',
    checkLoginIframe: false,
    // The organization claim (the tenant) is only issued when this scope is requested.
    scope: 'openid organization',
  });
}

/** A valid access token, refreshed when it is about to expire; sends the user back to sign-in when it cannot be. */
export async function getAccessToken(): Promise<string | undefined> {
  if (!keycloak) {
    return undefined;
  }
  try {
    await keycloak.updateToken(30);
  } catch {
    await keycloak.login();
  }
  return keycloak.token;
}

/** The name of the signed-in user for the top bar: the name claim, else the email, else nothing. */
export function currentUserName(): string {
  const claims = keycloak?.tokenParsed as { name?: string; email?: string } | undefined;
  return claims?.name ?? claims?.email ?? '';
}

export function signOut(): void {
  void keycloak?.logout({ redirectUri: window.location.origin });
}
