import { DatePipe } from '@angular/common';
import { Component, computed, ElementRef, inject, signal, viewChild } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AgoPipe } from '../shared/ago';
import { ReasonChip, RiskIndicator, StatusChip } from '../shared/bits';
import { Icon } from '../shared/icon';
import {
  ALL_REASONS,
  HIGH_RISK,
  reasonLook,
  RISK_LOOK,
  RiskLevel,
  riskLevel,
} from '../shared/labels';
import { Changes } from '../shared/pulse';
import { Sorter } from '../shared/sorter';
import { Notifier } from '../shared/toasts';
import { PageHeader, Paginator, SplitPane, StateView } from '../shared/ui';
import { CaseActionKind, CasesApi, CaseSummary } from './cases-api';
import { problemMessage } from './problem-message';

const PAGE_SIZE = 50;
type SummaryKey = RiskLevel | 'pending';

/**
 * Alerts Center (US-13, US-14): held payments that still need review, highest risk first, as the
 * server sorts them. The strip on top counts them by risk band (click to filter); the table can
 * be searched, filtered and re-sorted. Selecting a row opens the decision panel: write why, then
 * clear or escalate, three clicks (AC-US-13.3). Keys: j / k move, c / e choose and jump to the
 * comment, Ctrl+Enter sends. Filters work on the page the server sent; status and paging are
 * asked of the server.
 */
@Component({
  selector: 'app-alert-queue',
  imports: [
    DatePipe,
    FormsModule,
    RouterLink,
    AgoPipe,
    Icon,
    PageHeader,
    Paginator,
    ReasonChip,
    RiskIndicator,
    SplitPane,
    StateView,
    StatusChip,
  ],
  templateUrl: './alert-queue.html',
  styleUrl: './alert-queue.scss',
  host: { '(document:keydown)': 'onKey($event)' },
})
export class AlertQueue {
  private readonly api = inject(CasesApi);
  private readonly router = inject(Router);
  private readonly changes = inject(Changes);
  private readonly notifier = inject(Notifier);
  private readonly commentBox = viewChild<ElementRef<HTMLTextAreaElement>>('commentBox');

  protected readonly pageSize = PAGE_SIZE;
  protected readonly pageIndex = signal(0);
  protected readonly status = signal('');
  protected readonly page = rxResource({
    params: () => ({ page: this.pageIndex(), status: this.status() }),
    stream: ({ params }) =>
      this.api.queue(params.page, PAGE_SIZE, params.status ? [params.status] : []),
  });
  protected readonly loadedAt = computed(() =>
    (this.page.hasValue() ? this.page.value() : undefined) ? new Date() : null,
  );
  protected readonly items = computed<readonly CaseSummary[]>(() =>
    this.page.hasValue() ? this.page.value().items : [],
  );

  // filters
  protected readonly search = signal('');
  protected readonly severity = signal('');
  protected readonly category = signal('');
  protected readonly from = signal('');
  protected readonly to = signal('');
  protected readonly filtered = computed(
    () => !!(this.search() || this.severity() || this.category() || this.from() || this.to()),
  );

  protected readonly levels = (['critical', 'high', 'medium', 'low'] as const).map((key) => ({
    key,
    label: RISK_LOOK[key].label,
  }));
  protected readonly reasons = ALL_REASONS.map((key) => ({ key, label: reasonLook(key).label }));

  protected readonly sorter = new Sorter<CaseSummary, 'id' | 'risk' | 'opened'>({
    id: (c) => c.caseId,
    risk: (c) => c.riskScore,
    opened: (c) => c.openedAt,
  });

  private readonly matching = computed(() => {
    const q = this.search().trim().toLowerCase();
    const sev = this.severity();
    const cat = this.category();
    const from = this.from() ? new Date(this.from() + 'T00:00:00').getTime() : null;
    const to = this.to() ? new Date(this.to() + 'T23:59:59.999').getTime() : null;
    return this.items().filter((c) => {
      const at = new Date(c.openedAt).getTime();
      return (
        (!q || c.caseId.includes(q) || c.paymentId.includes(q)) &&
        (!sev ||
          (sev === 'pending' ? c.status !== 'PENDING_APPROVAL' : riskLevel(c.riskScore) === sev)) &&
        (!cat || c.holdReasons.includes(cat)) &&
        (from === null || at >= from) &&
        (to === null || at <= to)
      );
    });
  });
  protected readonly rows = this.sorter.sorted(this.matching);

  protected readonly selected = signal(0);
  protected readonly current = computed(() => {
    const rows = this.rows();
    return rows.length ? rows[Math.min(this.selected(), rows.length - 1)] : undefined;
  });

  protected readonly subtitle = computed(() => {
    const total = (this.page.hasValue() ? this.page.value() : undefined)?.total;
    return total === undefined
      ? ''
      : $localize`:@@alerts.subtitle:${total}:total: active alerts, highest risk first`;
  });

  /** Counts per band, on the page the server sent. */
  protected readonly summary = computed(() => {
    const items = this.items();
    const count = (l: RiskLevel) => items.filter((i) => riskLevel(i.riskScore) === l).length;
    return [
      ...this.levels.map((l) => ({
        key: l.key as SummaryKey,
        label: l.label,
        count: count(l.key),
      })),
      {
        key: 'pending' as SummaryKey,
        label: $localize`:@@alerts.pendingReview:Pending review`,
        count: items.filter((i) => i.status !== 'PENDING_APPROVAL').length,
      },
    ];
  });

  protected readonly action = signal<CaseActionKind>('CLEAR');
  protected readonly comment = signal('');
  protected readonly sending = signal(false);
  protected readonly message = signal<{
    kind: 'ok' | 'error';
    text: string;
    pending?: boolean;
  } | null>(null);

  protected readonly secondPerson = $localize`:@@alerts.secondPerson:Needs a supervisor's approval`;

  /** Same rule as the server: escalating always, clearing only at high risk. */
  protected needsSecond(item: CaseSummary, action: CaseActionKind): boolean {
    return action === 'ESCALATE' || Number(item.riskScore) >= HIGH_RISK;
  }

  protected toggleSeverity(key: string): void {
    this.severity.update((s) => (s === key ? '' : key));
  }

  protected setStatus(status: string): void {
    this.status.set(status);
    this.pageIndex.set(0);
  }

  protected clearFilters(): void {
    this.search.set('');
    this.severity.set('');
    this.category.set('');
    this.from.set('');
    this.to.set('');
  }

  protected reload(): void {
    this.page.reload();
    this.changes.bump();
  }

  protected openCase(caseId: string): void {
    void this.router.navigate(['/cases', caseId]);
  }

  protected select(index: number): void {
    this.selected.set(index);
  }

  protected choose(action: CaseActionKind): void {
    this.action.set(action);
    this.commentBox()?.nativeElement.focus();
  }

  protected send(action: CaseActionKind): void {
    const item = this.current();
    const comment = this.comment().trim();
    if (!item || this.sending()) {
      return;
    }
    this.action.set(action);
    if (comment.length === 0) {
      this.message.set({
        kind: 'error',
        text: $localize`:@@alerts.commentRequired:Write why before you clear or escalate.`,
      });
      this.commentBox()?.nativeElement.focus();
      return;
    }
    this.sending.set(true);
    this.api.act(item.caseId, action, comment).subscribe({
      next: (result) => {
        this.sending.set(false);
        this.comment.set('');
        const pending = result.status === 'PENDING_APPROVAL';
        const text = pending
          ? $localize`:@@alerts.pending:Sent for approval: a supervisor must confirm this decision.`
          : $localize`:@@alerts.cleared:Cleared. The payment can go ahead.`;
        this.message.set({ kind: 'ok', pending, text });
        this.page.reload();
        this.changes.bump();
      },
      error: (e: unknown) => {
        this.sending.set(false);
        const text = problemMessage(e);
        this.message.set({ kind: 'error', text });
        this.notifier.show('error', text);
      },
    });
  }

  protected onKey(event: KeyboardEvent): void {
    const target = event.target as HTMLElement | null;
    const typing = !!target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName);
    if (typing) {
      if (
        target?.tagName === 'TEXTAREA' &&
        event.key === 'Enter' &&
        (event.ctrlKey || event.metaKey)
      ) {
        this.send(this.action());
        event.preventDefault();
      }
      return; // other keys are just typing
    }
    const last = this.rows().length - 1;
    if (last < 0 || event.ctrlKey || event.metaKey || event.altKey) {
      return;
    }
    if (event.key === 'j' || event.key === 'ArrowDown') {
      this.selected.update((i) => Math.min(i + 1, last));
      event.preventDefault();
    } else if (event.key === 'k' || event.key === 'ArrowUp') {
      this.selected.update((i) => Math.max(i - 1, 0));
      event.preventDefault();
    } else if (event.key === 'c') {
      this.choose('CLEAR');
      event.preventDefault();
    } else if (event.key === 'e') {
      this.choose('ESCALATE');
      event.preventDefault();
    }
  }
}
