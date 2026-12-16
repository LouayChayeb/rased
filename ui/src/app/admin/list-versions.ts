import { DatePipe } from '@angular/common';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { problemMessage } from '../alerts/problem-message';
import { AgoPipe } from '../shared/ago';
import { Icon } from '../shared/icon';
import { PageHeader, Paginator, StateView } from '../shared/ui';
import { ConsoleApi } from '../console/console-api';
import { Changes } from '../shared/pulse';
import { AdminApi, ListVersionSummary } from './admin-api';

/** How often, and how many times, the screen looks for the new version after "Download now". */
const POLL_MS = 5000;
const POLL_TIMES = 24;

/**
 * Sanctions Lists (US-04, FR-LST-05, FR-AUD-02): per list, the version in use, when it was
 * downloaded, how many entries and where from; every stored version with its changes and
 * checksum; "Download now" to fetch the lists without waiting for the schedule; and the entries
 * of any version, searchable by name or alias. Admin only: the route is open to any signed-in user, but the API answers 403 to
 * everyone else, and the screen says so.
 */
@Component({
  selector: 'app-list-versions',
  imports: [DatePipe, AgoPipe, Icon, PageHeader, Paginator, StateView],
  templateUrl: './list-versions.html',
  styleUrl: './list-versions.scss',
})
export class ListVersions {
  private readonly api = inject(AdminApi);
  private readonly changes = inject(Changes);

  protected readonly versions = rxResource({ stream: () => this.api.listVersions() });
  private readonly console = inject(ConsoleApi);
  protected readonly downloading = signal(false);
  protected readonly downloadError = signal<string | null>(null);

  /** The version whose entries are open, its search and page. */
  protected readonly browsing = signal<string | null>(null);
  protected readonly entryQuery = signal('');
  protected readonly entryPageIndex = signal(0);
  protected readonly entrySize = 50;
  protected readonly entries = rxResource({
    params: () => {
      const id = this.browsing();
      return id ? { id, q: this.entryQuery(), page: this.entryPageIndex() } : undefined;
    },
    stream: ({ params }) =>
      this.console.listEntries(params.id, params.q, params.page, this.entrySize),
  });
  protected readonly entryPage = computed(() =>
    this.entries.hasValue() ? this.entries.value() : undefined,
  );

  private poll: ReturnType<typeof setInterval> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.stopPolling());
  }

  /** One group per list (OFAC, UN, ...), each newest first, as the server sorts them. */
  protected readonly groups = computed(() => {
    const groups = new Map<string, ListVersionSummary[]>();
    for (const v of (this.versions.hasValue() ? this.versions.value() : undefined) ?? []) {
      groups.set(v.source, [...(groups.get(v.source) ?? []), v]);
    }
    return [...groups].map(([source, versions]) => ({
      source,
      versions,
      current: versions.find((v) => v.current) ?? null,
    }));
  });

  protected readonly source = signal('');
  protected readonly shown = computed(() =>
    ((this.versions.hasValue() ? this.versions.value() : undefined) ?? []).filter(
      (v) => !this.source() || v.source === this.source(),
    ),
  );

  protected forbidden(): boolean {
    const e = this.versions.error() as { status?: number } | undefined;
    return e?.status === 403;
  }

  protected download(): void {
    this.downloading.set(true);
    this.downloadError.set(null);
    const before = (this.versions.hasValue() ? this.versions.value() : undefined)?.length ?? 0;
    this.api.refreshLists().subscribe({
      next: () => {
        let left = POLL_TIMES;
        this.stopPolling();
        this.poll = setInterval(() => {
          this.versions.reload();
          const now = (this.versions.hasValue() ? this.versions.value() : undefined)?.length ?? 0;
          if (now !== before || --left <= 0) {
            this.stopPolling();
            this.downloading.set(false);
            this.changes.bump();
          }
        }, POLL_MS);
      },
      error: (e: unknown) => {
        this.downloading.set(false);
        this.downloadError.set(problemMessage(e));
      },
    });
  }

  protected browse(versionId: string): void {
    this.browsing.set(this.browsing() === versionId ? null : versionId);
    this.entryQuery.set('');
    this.entryPageIndex.set(0);
  }

  protected searchEntries(q: string): void {
    this.entryQuery.set(q);
    this.entryPageIndex.set(0);
  }

  private stopPolling(): void {
    if (this.poll) {
      clearInterval(this.poll);
      this.poll = undefined;
    }
  }
}
