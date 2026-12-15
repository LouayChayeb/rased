import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { problemMessage } from '../alerts/problem-message';
import { Icon } from '../ui/icon';
import { AdminApi, ChainCheck } from './admin-api';

/**
 * Administration (US-04, FR-LST-05, FR-AUD-02): every stored sanctions-list version, newest first,
 * with its date, checksum, entry count and what changed since the previous version; and a button
 * that checks the audit hash chain now. Admin only: the route is open to any signed-in user, but
 * the API answers 403 to everyone else, and the screen says so.
 */
@Component({
  selector: 'app-list-versions',
  imports: [DatePipe, Icon],
  templateUrl: './list-versions.html',
  styleUrl: './list-versions.scss',
})
export class ListVersions {
  private readonly api = inject(AdminApi);

  protected readonly versions = rxResource({ stream: () => this.api.listVersions() });
  protected readonly check = signal<ChainCheck | null>(null);
  protected readonly checking = signal(false);
  protected readonly checkError = signal<string | null>(null);

  /** The version of each list that screening uses now. */
  protected readonly current = computed(() =>
    this.versions.hasValue() ? this.versions.value().filter((v) => v.current) : [],
  );

  /** Which of the four drawn blocks turns red when the chain is broken (decorative). */
  protected readonly broken = computed(() => (this.check()?.valid === false ? 3 : null));

  protected readonly downloading = signal(false);
  protected readonly downloadError = signal<string | null>(null);

  /** Starts a download, then looks for the new versions a few times while it runs. */
  protected download(): void {
    this.downloading.set(true);
    this.downloadError.set(null);
    this.api.refreshLists().subscribe({
      next: () => {
        for (const ms of [4_000, 12_000, 30_000]) {
          setTimeout(() => this.versions.reload(), ms);
        }
        setTimeout(() => this.downloading.set(false), 30_000);
      },
      error: (e: unknown) => {
        this.downloading.set(false);
        this.downloadError.set(problemMessage(e));
      },
    });
  }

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
