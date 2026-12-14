import { PassedInitialConfig } from 'angular-auth-oidc-client';

/**
 * Login with Keycloak (US-26), OpenID Connect authorization code flow with PKCE: the browser is
 * sent to Keycloak's login page and comes back with a one-time code, which the library exchanges
 * for tokens. The app never sees the password, and PKCE stops a stolen code from being used.
 *
 * The realm and the client `rased-ui` are defined in infra/keycloak/rased-realm.json.
 */
export const authConfig: PassedInitialConfig = {
  config: {
    authority: 'http://localhost:8180/realms/rased',
    clientId: 'rased-ui',
    // Back to the language the user was in (/en/ or /fr/ in a localized build, / in dev).
    redirectUrl: document.baseURI,
    postLogoutRedirectUri: document.baseURI,
    scope: 'openid profile',
    responseType: 'code',
    // Access tokens last 5 minutes; the library renews them in the background with the refresh token.
    silentRenew: true,
    useRefreshToken: true,
    renewTimeBeforeTokenExpiresInSeconds: 30,
    // Calls to our own API get "Authorization: Bearer <access token>"; calls elsewhere don't.
    secureRoutes: ['/api/'],
    // Tokens live in the tab's sessionStorage (the library default), gone when the tab closes.
  },
};
