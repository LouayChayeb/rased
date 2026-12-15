import { HttpClient, HttpParams } from '@angular/common/http';
import { effect, inject, Injectable, signal } from '@angular/core';
import { CurrentUser } from '../auth/current-user';
import { ListVersionSummary } from '../admin/admin-api';
import { QueuePage, PendingApproval } from '../alerts/cases-api';

/** Bumped by a screen after it changes cases or approvals, so the live numbers catch up. */
@Injectable({ providedIn: 'root' })
export class Changes {
  readonly version = signal(0);

  bump(): void {
    this.version.update((v) => v + 1);
  }
}

/**
 * The live numbers shown on the menu and the home tiles: open alerts and approvals waiting. Each
 * is only asked for when the user's role may see it, so nobody gets a 403. They are
 * asked again whenever a screen reports a change through `Changes`.
 */
@Injectable({ providedIn: 'root' })
export class Pulse {
  private readonly http = inject(HttpClient);
  private readonly currentUser = inject(CurrentUser);
  private readonly changes = inject(Changes);

  readonly openAlerts = signal<number | null>(null);
  readonly waitingApprovals = signal<number | null>(null);
  /** Lists in use right now, for admins. */
  readonly listsInUse = signal<readonly ListVersionSummary[] | null>(null);

  constructor() {
    effect(() => {
      this.changes.version();
      if (this.currentUser.user()) {
        this.refresh();
      }
    });
  }

  refresh(): void {
    const reviews = this.currentUser.hasRole('analyst') || this.currentUser.hasRole('supervisor');
    if (reviews) {
      const params = new HttpParams().set('page', 0).set('size', 1);
      this.http.get<QueuePage>('/api/v1/cases', { params }).subscribe({
        next: (p) => this.openAlerts.set(p.total),
        error: () => this.openAlerts.set(null),
      });
    }
    if (this.currentUser.hasRole('supervisor')) {
      this.http.get<readonly PendingApproval[]>('/api/v1/approvals').subscribe({
        next: (a) => this.waitingApprovals.set(a.length),
        error: () => this.waitingApprovals.set(null),
      });
    }
    if (this.currentUser.hasRole('admin')) {
      this.http.get<readonly ListVersionSummary[]>('/api/v1/lists/versions').subscribe({
        next: (v) => this.listsInUse.set(v.filter((x) => x.current)),
        error: () => this.listsInUse.set(null),
      });
    }
  }
}
