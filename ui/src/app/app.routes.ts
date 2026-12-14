import { Routes } from '@angular/router';
import { autoLoginPartialRoutesGuard } from 'angular-auth-oidc-client';
import { AlertQueue } from './alerts/alert-queue';
import { Home } from './home/home';

export const routes: Routes = [
  // Every screen needs a signed-in user; the guard sends anyone else to the Keycloak login page.
  { path: '', component: Home, canActivate: [autoLoginPartialRoutesGuard] },
  { path: 'alerts', component: AlertQueue, canActivate: [autoLoginPartialRoutesGuard] },
  { path: '**', redirectTo: '' },
];
