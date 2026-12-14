import { Routes } from '@angular/router';
import { autoLoginPartialRoutesGuard } from 'angular-auth-oidc-client';
import { ListVersions } from './admin/list-versions';
import { AlertQueue } from './alerts/alert-queue';
import { Approvals } from './approvals/approvals';
import { CaseDetailPage } from './cases/case-detail';
import { Home } from './home/home';

export const routes: Routes = [
  // Every screen needs a signed-in user; the guard sends anyone else to the Keycloak login page.
  { path: '', component: Home, canActivate: [autoLoginPartialRoutesGuard] },
  { path: 'alerts', component: AlertQueue, canActivate: [autoLoginPartialRoutesGuard] },
  {
    path: 'cases/:caseId',
    component: CaseDetailPage,
    canActivate: [autoLoginPartialRoutesGuard],
  },
  { path: 'admin', component: ListVersions, canActivate: [autoLoginPartialRoutesGuard] },
  { path: 'approvals', component: Approvals, canActivate: [autoLoginPartialRoutesGuard] },
  { path: '**', redirectTo: '' },
];
