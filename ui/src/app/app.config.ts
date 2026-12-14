import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import {
  authInterceptor,
  provideAuth,
  withAppInitializerAuthCheck,
} from 'angular-auth-oidc-client';
import { routes } from './app.routes';
import { authConfig } from './auth/auth.config';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    // On start, finish a login that just came back from Keycloak, or restore the session.
    provideAuth(authConfig, withAppInitializerAuthCheck()),
    // Adds the access token to calls to our API (secureRoutes in authConfig).
    provideHttpClient(withInterceptors([authInterceptor()])),
  ],
};
