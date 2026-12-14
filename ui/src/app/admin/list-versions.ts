import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { problemMessage } from '../alerts/problem-message';
import { AdminApi, ChainCheck } from './admin-api';

/**
 * Administration (US-04, FR-LST-05, FR-AUD-02): every stored sanctions-list version, newest first,
 * with its date, checksum, entry count and what changed since the previous version; and a button
 * that checks the audit hash chain now. Admin only: the route is open to any signed-in user, but
 * the API answers 403 to everyone else, and the screen says so.
 */
@Component({
  selector: 'app-list-versions',
  imports: [DatePipe],
  templateUrl: './list-versions.html',
  styleUrl: './list-versions.scss',
})
export class ListVersions {
  private readonly api = inject(AdminApi);

  protected readonly versions = rxResource({ stream: () => this.api.listVersions() });
  protected readonly check = signal<ChainCheck | null>(null);
  protected readonly checking = signal(false);
  protected readonly checkError = signal<string | null>(null);

  protected forbidden(): boolean {
    const e = this.versions.error() as { status?: number } | undefined;
    return e?.status === 403;
  }

  protected verify(): void {
    this.checking.set(true);
    this.checkError.set(null);
    this.api.verifyAuditChain().subscribe({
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
}
