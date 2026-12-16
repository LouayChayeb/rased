import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { of } from 'rxjs';
import { CaseDetail, CasesApi, CaseSummary } from '../alerts/cases-api';
import { AgoPipe } from '../shared/ago';
import { ReasonChip, RiskIndicator, StatusChip } from '../shared/bits';
import { Icon } from '../shared/icon';
import { ruleLook } from '../shared/labels';
import { Sorter } from '../shared/sorter';
import { PageHeader, Paginator, SplitPane, StateView, Timeline, TimelineItem } from '../shared/ui';
import { CaseActions } from './case-actions';
import { caseHistory } from './case-history';

const PAGE_SIZE = 50;

interface Tab {
  readonly key: string;
  readonly label: string;
  readonly statuses: readonly string[];
}

/**
 * Case Management: every case by state, in a list on the left, and the selected case's summary
 * and actions on the right (drag the bar to resize). The tabs ask the server for the statuses;
 * search and sort work on the page it sent. "Investigate" opens the full investigation view.
 */
@Component({
  selector: 'app-case-management',
  imports: [
    DatePipe,
    DecimalPipe,
    RouterLink,
    AgoPipe,
    CaseActions,
    Icon,
    PageHeader,
    Paginator,
    ReasonChip,
    RiskIndicator,
    SplitPane,
    StateView,
    StatusChip,
    Timeline,
  ],
  templateUrl: './case-management.html',
  styleUrl: './case-management.scss',
})
export class CaseManagement {
  private readonly api = inject(CasesApi);

  protected readonly tabs: readonly Tab[] = [
    {
      key: 'active',
      label: $localize`:@@cases.tab.active:Active`,
      statuses: ['OPEN', 'IN_REVIEW', 'PENDING_APPROVAL'],
    },
    {
      key: 'review',
      label: $localize`:@@status.open:Awaiting review`,
      statuses: ['OPEN', 'IN_REVIEW'],
    },
    {
      key: 'approval',
      label: $localize`:@@status.pending:Awaiting supervisor`,
      statuses: ['PENDING_APPROVAL'],
    },
    {
      key: 'escalated',
      label: $localize`:@@status.escalated:Escalated`,
      statuses: ['ESCALATED', 'REPORT_DRAFTED'],
    },
    { key: 'cleared', label: $localize`:@@status.cleared:Cleared`, statuses: ['CLEARED'] },
  ];
  protected readonly tab = signal(this.tabs[0]);
  protected readonly pageSize = PAGE_SIZE;
  protected readonly pageIndex = signal(0);
  protected readonly search = signal('');

  protected readonly list = rxResource({
    params: () => ({ page: this.pageIndex(), statuses: this.tab().statuses }),
    stream: ({ params }) => this.api.queue(params.page, PAGE_SIZE, params.statuses),
  });
  private readonly items = computed<readonly CaseSummary[]>(
    () => (this.list.hasValue() ? this.list.value() : undefined)?.items ?? [],
  );
  protected readonly sorter = new Sorter<CaseSummary, 'id' | 'risk' | 'opened' | 'status'>({
    id: (c) => c.caseId,
    risk: (c) => c.riskScore,
    opened: (c) => c.openedAt,
    status: (c) => c.status,
  });
  private readonly matching = computed(() => {
    const q = this.search().trim().toLowerCase();
    return q
      ? this.items().filter((c) => c.caseId.includes(q) || c.paymentId.includes(q))
      : this.items();
  });
  protected readonly rows = this.sorter.sorted(this.matching);

  protected readonly selectedId = signal<string | null>(null);
  protected readonly detail = rxResource({
    params: () => this.selectedId(),
    stream: ({ params }) => (params ? this.api.detail(params) : of(null)),
  });

  protected readonly history = computed<TimelineItem[]>(() => {
    const c = this.detail.hasValue() ? this.detail.value() : undefined;
    return c ? caseHistory(c) : [];
  });

  protected rule(rule: string) {
    return ruleLook(rule);
  }

  protected hits(c: CaseDetail) {
    return c.evidence.filter((e) => e.hit);
  }

  protected setTab(t: Tab): void {
    this.tab.set(t);
    this.pageIndex.set(0);
    this.selectedId.set(null);
  }

  protected select(c: CaseSummary): void {
    this.selectedId.set(c.caseId);
  }

  protected acted(): void {
    this.list.reload();
    this.detail.reload();
  }
}
