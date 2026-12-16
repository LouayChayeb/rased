import { DatePipe, DecimalPipe, PercentPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { ConsoleApi, Dashboard as DashboardData } from '../console/console-api';
import { StatusChip } from '../shared/bits';
import { Column, Columns, ColumnSeries } from '../shared/charts';
import { Icon } from '../shared/icon';
import { ALL_STATUSES, HIGH_RISK, reasonLook } from '../shared/labels';
import { PageHeader, StateView } from '../shared/ui';

/** Chart colours: a validated pair on the dark panel (dataviz validator, all checks pass). */
export const CHART = { passed: '#3987e8', held: '#cf8f2c', single: '#3987e8' } as const;

const WINDOWS = [
  { hours: 24, label: $localize`:@@dash.window.day:24 hours` },
  { hours: 24 * 7, label: $localize`:@@dash.window.week:7 days` },
  { hours: 24 * 30, label: $localize`:@@dash.window.month:30 days` },
];

/**
 * Dashboard: what was screened, why payments were held and what waits for people, counted by
 * the server from stored decisions and cases. No number here is estimated.
 */
@Component({
  selector: 'app-dashboard',
  imports: [
    DatePipe,
    DecimalPipe,
    PercentPipe,
    RouterLink,
    Columns,
    Icon,
    PageHeader,
    StateView,
    StatusChip,
  ],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard {
  private readonly api = inject(ConsoleApi);

  protected readonly windows = WINDOWS;
  protected readonly hours = signal(24);
  protected readonly data = rxResource({
    params: () => this.hours(),
    stream: ({ params }) => this.api.dashboard(params),
  });
  protected readonly d = computed<DashboardData | undefined>(() =>
    this.data.hasValue() ? this.data.value() : undefined,
  );

  protected readonly flowSeries: readonly ColumnSeries[] = [
    { name: $localize`:@@payments.passed:Passed`, color: CHART.passed },
    { name: $localize`:@@payments.held:Held`, color: CHART.held },
  ];
  protected readonly riskSeries: readonly ColumnSeries[] = [
    { name: $localize`:@@dash.decisions:Decisions`, color: CHART.single },
  ];
  protected readonly riskRef = HIGH_RISK * 10;
  protected readonly riskRefLabel = $localize`:@@dash.fourEyes:0.85 · second person`;

  protected readonly holdRate = computed(() => {
    const d = this.d();
    return d && d.screened.total ? d.screened.held / d.screened.total : null;
  });

  /** Hours for one day, days for longer windows (local time). */
  protected readonly flow = computed<Column[]>(() => {
    const d = this.d();
    if (!d) {
      return [];
    }
    if (this.hours() <= 48) {
      return d.hourly.map((h, i) => {
        const at = new Date(h.start);
        const hh = at.getHours().toString().padStart(2, '0');
        return {
          label: at.toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' }),
          tick: i % 6 === 0 ? hh + ':00' : '',
          values: [h.passed, h.held],
        };
      });
    }
    const days = new Map<string, { label: string; tick: string; p: number; h: number }>();
    for (const h of d.hourly) {
      const at = new Date(h.start);
      const key = at.toDateString();
      const day =
        days.get(key) ??
        days
          .set(key, {
            label: at.toLocaleDateString(undefined, { dateStyle: 'medium' }),
            tick: at.toLocaleDateString(undefined, { day: 'numeric', month: 'short' }),
            p: 0,
            h: 0,
          })
          .get(key)!;
      day.p += h.passed;
      day.h += h.held;
    }
    const all = [...days.values()];
    const every = all.length > 10 ? 5 : 1;
    return all.map((x, i) => ({
      label: x.label,
      tick: i % every === 0 ? x.tick : '',
      values: [x.p, x.h],
    }));
  });

  protected readonly risk = computed<Column[]>(() =>
    (this.d()?.riskHistogram ?? []).map((n, i) => ({
      label: `${(i / 10).toFixed(1)}–${((i + 1) / 10).toFixed(1)}`,
      tick: i % 2 === 0 ? (i / 10).toFixed(1) : '',
      values: [n],
    })),
  );

  protected readonly reasons = computed(() => {
    const r = this.d()?.holdReasons ?? {};
    const max = Math.max(1, ...Object.values(r));
    return Object.entries(r)
      .sort((a, b) => b[1] - a[1])
      .map(([key, n]) => ({ key, n, look: reasonLook(key), pct: (n / max) * 100 }));
  });

  protected readonly cases = computed(() => {
    const c = this.d()?.cases ?? {};
    return ALL_STATUSES.map((s) => ({ status: s, n: c[s] ?? 0 }));
  });
  protected readonly awaitingReview = computed(() => {
    const c = this.d()?.cases ?? {};
    return (c['OPEN'] ?? 0) + (c['IN_REVIEW'] ?? 0);
  });
}
