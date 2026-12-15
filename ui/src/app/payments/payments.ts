import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { ConsoleApi, PaymentFilter, PaymentRow } from '../console/console-api';
import { AgoPipe } from '../shared/ago';
import { ReasonChip, RiskIndicator } from '../shared/bits';
import { Icon } from '../shared/icon';
import { PageHeader, Paginator, SplitPane, StateView } from '../shared/ui';

const PAGE_SIZE = 50;
const EMPTY: PaymentFilter = { outcome: '', from: '', to: '', q: '' };

/**
 * Payment Monitoring: every screened payment, newest first, with its outcome. The server filters
 * and pages; selecting a row shows the payment beside the list. Accounts are masked here.
 */
@Component({
  selector: 'app-payments',
  imports: [
    DatePipe,
    DecimalPipe,
    RouterLink,
    AgoPipe,
    Icon,
    PageHeader,
    Paginator,
    ReasonChip,
    RiskIndicator,
    SplitPane,
    StateView,
  ],
  templateUrl: './payments.html',
  styleUrl: './payments.scss',
})
export class Payments {
  private readonly api = inject(ConsoleApi);

  protected readonly allLabel = $localize`:@@payments.all:All`;
  protected readonly heldLabel = $localize`:@@payments.held:Held`;
  protected readonly passedLabel = $localize`:@@payments.passed:Passed`;
  protected readonly payerLabel = $localize`:@@case.debtor:Payer`;
  protected readonly payeeLabel = $localize`:@@case.creditor:Payee`;
  protected readonly emptyLabel = $localize`:@@payments.empty:No payment has been screened yet.`;
  protected readonly noMatchLabel = $localize`:@@payments.noMatch:No payment matches these filters.`;

  protected readonly pageSize = PAGE_SIZE;
  protected readonly pageIndex = signal(0);
  protected readonly filter = signal<PaymentFilter>(EMPTY);
  protected readonly filtered = computed(() => {
    const f = this.filter();
    return !!(f.outcome || f.from || f.to || f.q);
  });

  protected readonly list = rxResource({
    params: () => ({ f: this.filter(), page: this.pageIndex() }),
    stream: ({ params }) => this.api.payments(params.f, params.page, PAGE_SIZE),
  });
  protected readonly rows = computed<readonly PaymentRow[]>(() =>
    this.list.hasValue() ? this.list.value().items : [],
  );
  protected readonly total = computed(() => (this.list.hasValue() ? this.list.value().total : 0));

  protected readonly selectedId = signal<string | null>(null);
  protected readonly current = computed(() =>
    this.rows().find((r) => r.paymentId === this.selectedId()),
  );

  protected readonly subtitle = computed(() =>
    this.list.hasValue()
      ? $localize`:@@payments.subtitle:${this.total()}:total: screened payments, newest first`
      : '',
  );

  protected set<K extends keyof PaymentFilter>(key: K, value: PaymentFilter[K]): void {
    this.filter.update((f) => ({ ...f, [key]: value }));
    this.pageIndex.set(0);
  }

  protected clear(): void {
    this.filter.set(EMPTY);
    this.pageIndex.set(0);
  }

  protected select(r: PaymentRow): void {
    this.selectedId.set(this.selectedId() === r.paymentId ? null : r.paymentId);
  }
}
