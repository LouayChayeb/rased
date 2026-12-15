import { DatePipe, JsonPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { AdminApi, ChainCheck } from '../admin/admin-api';
import { problemMessage } from '../alerts/problem-message';
import { AuditRow, ConsoleApi } from '../console/console-api';
import { Icon } from '../shared/icon';
import { PageHeader, StateView } from '../shared/ui';

/**
 * Audit Trail: the tamper-evident log, newest first. Each row shows whether its hash still matches
 * its content and whether it still points at the entry before it; "Check the whole chain" runs the
 * server's full verification from the first entry.
 */
@Component({
  selector: 'app-audit-trail',
  imports: [DatePipe, JsonPipe, Icon, PageHeader, StateView],
  templateUrl: './audit-trail.html',
  styleUrl: './audit-trail.scss',
})
export class AuditTrail {
  private readonly api = inject(ConsoleApi);
  private readonly admin = inject(AdminApi);

  protected readonly type = signal('');
  protected readonly actor = signal('');
  protected readonly types = rxResource({ stream: () => this.api.auditTypes() });

  /** Older pages are appended below as "Load older" is pressed. */
  protected readonly rows = signal<readonly AuditRow[]>([]);
  protected readonly total = signal<number | null>(null);
  protected readonly nextBefore = signal<number | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly open = signal<number | null>(null);

  protected readonly check = signal<ChainCheck | null>(null);
  protected readonly checking = signal(false);
  protected readonly checkError = signal<string | null>(null);

  protected readonly subtitle = computed(() => {
    const t = this.total();
    return t === null ? '' : $localize`:@@audit.subtitle:${t}:total: entries, newest first`;
  });

  constructor() {
    this.load(true);
  }

  protected setType(v: string): void {
    this.type.set(v);
    this.load(true);
  }

  protected setActor(v: string): void {
    this.actor.set(v);
    this.load(true);
  }

  protected load(reset: boolean): void {
    this.loading.set(true);
    this.error.set(null);
    const before = reset ? null : this.nextBefore();
    this.api.audit(before, this.type(), this.actor()).subscribe({
      next: (p) => {
        this.rows.set(reset ? p.items : [...this.rows(), ...p.items]);
        this.total.set(p.total);
        this.nextBefore.set(p.nextBefore);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(problemMessage(e));
      },
    });
  }

  protected toggle(seq: number): void {
    this.open.set(this.open() === seq ? null : seq);
  }

  protected verify(): void {
    this.checking.set(true);
    this.checkError.set(null);
    this.admin.verifyAuditChain().subscribe({
      next: (r) => {
        this.checking.set(false);
        this.check.set(r);
      },
      error: (e: unknown) => {
        this.checking.set(false);
        this.checkError.set(problemMessage(e));
      },
    });
  }

  protected short(hash: string): string {
    return hash.slice(0, 10) + '…';
  }
}
