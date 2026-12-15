import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';
import { autoLoginPartialRoutesGuard, OidcSecurityService } from 'angular-auth-oidc-client';
import { map } from 'rxjs';
import { userFromAccessToken } from './auth/current-user';
import { navFor } from './shell/nav';

const guard = [autoLoginPartialRoutesGuard];

/** The first screen of the menu the user's role opens. */
const landing = () => {
  const router = inject(Router);
  return inject(OidcSecurityService)
    .getAccessToken()
    .pipe(
      map((token) => {
        const first = navFor(userFromAccessToken(token)?.roles ?? [])[0];
        return router.parseUrl(first ? first.path : '/settings');
      }),
    );
};

/** Every screen needs a signed-in user; the guard sends anyone else to the Keycloak login page.
 * Screens load on first visit, so the graph library is only fetched where a graph is shown. */
export const routes: Routes = [
  { path: '', pathMatch: 'full', canActivate: [...guard, landing], children: [] },
  {
    path: 'dashboard',
    canActivate: guard,
    loadComponent: () => import('./dashboard/dashboard').then((m) => m.Dashboard),
  },
  {
    path: 'payments',
    canActivate: guard,
    loadComponent: () => import('./payments/payments').then((m) => m.Payments),
  },
  {
    path: 'alerts',
    canActivate: guard,
    loadComponent: () => import('./alerts/alert-queue').then((m) => m.AlertQueue),
  },
  {
    path: 'cases',
    canActivate: guard,
    loadComponent: () => import('./cases/case-management').then((m) => m.CaseManagement),
  },
  {
    path: 'cases/:caseId',
    canActivate: guard,
    loadComponent: () => import('./cases/case-detail').then((m) => m.CaseDetailPage),
  },
  {
    path: 'approvals',
    canActivate: guard,
    loadComponent: () => import('./approvals/approvals').then((m) => m.Approvals),
  },
  {
    path: 'entities',
    canActivate: guard,
    loadComponent: () => import('./entities/entity-explorer').then((m) => m.EntityExplorer),
  },
  {
    path: 'lists',
    canActivate: guard,
    loadComponent: () => import('./admin/list-versions').then((m) => m.ListVersions),
  },
  {
    path: 'audit',
    canActivate: guard,
    loadComponent: () => import('./audit/audit-trail').then((m) => m.AuditTrail),
  },
  {
    path: 'system',
    canActivate: guard,
    loadComponent: () => import('./system/system-monitoring').then((m) => m.SystemMonitoring),
  },
  {
    path: 'settings',
    canActivate: guard,
    loadComponent: () => import('./settings/settings').then((m) => m.Settings),
  },
  { path: 'admin', redirectTo: 'lists' },
  { path: '**', redirectTo: '' },
];
