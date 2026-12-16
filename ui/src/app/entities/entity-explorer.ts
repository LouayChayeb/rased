import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, signal, viewChild } from '@angular/core';
import { Router } from '@angular/router';
import { problemMessage } from '../alerts/problem-message';
import { ConsoleApi, GraphKind } from '../console/console-api';
import { EntityGraph, GraphSelection } from '../graph/entity-graph';
import { ENTITY_LOOK, GraphData, GraphNode } from '../graph/graph-model';
import { Icon } from '../shared/icon';
import { PageHeader, StateView } from '../shared/ui';
import { expandQuery, merge } from './explorer-model';

const EMPTY: GraphData = { nodes: [], edges: [] };

/**
 * Entity Explorer: start from a party, a masked account or a payment, then double-click (or
 * "Expand") any party, account or payment to bring in its own payments. Everything drawn comes
 * from stored payments and decisions.
 */
@Component({
  selector: 'app-entity-explorer',
  imports: [DatePipe, EntityGraph, Icon, PageHeader, StateView],
  templateUrl: './entity-explorer.html',
  styleUrl: './entity-explorer.scss',
})
export class EntityExplorer {
  private readonly api = inject(ConsoleApi);
  private readonly router = inject(Router);
  private readonly graphView = viewChild(EntityGraph);

  /** From the URL (?kind=PARTY&key=...), e.g. a link from Payment Monitoring. */
  readonly kind = input<string>();
  readonly key = input<string>();

  protected readonly kinds: readonly { key: GraphKind; label: string; placeholder: string }[] = [
    {
      key: 'PARTY',
      label: $localize`:@@entities.kind.party:Party`,
      placeholder: $localize`:@@entities.ph.party:Name as written`,
    },
    {
      key: 'ACCOUNT',
      label: $localize`:@@entities.kind.account:Account`,
      placeholder: $localize`:@@entities.ph.account:Masked, e.g. TN59 •••• 1234`,
    },
    {
      key: 'PAYMENT',
      label: $localize`:@@entities.kind.payment:Payment`,
      placeholder: $localize`:@@entities.ph.payment:Payment id`,
    },
  ];
  protected readonly formKind = signal<GraphKind>('PARTY');
  protected readonly formKey = signal('');
  protected readonly placeholder = computed(
    () => this.kinds.find((k) => k.key === this.formKind())!.placeholder,
  );

  protected readonly data = signal<GraphData>(EMPTY);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly truncated = signal(false);
  protected readonly selection = signal<GraphSelection>(null);
  protected readonly started = signal(false);

  protected readonly selectedNode = computed(() => {
    const s = this.selection();
    return s?.kind === 'node' ? s.node : null;
  });
  protected readonly canExpand = computed(() => {
    const n = this.selectedNode();
    return !!n && expandQuery(n) !== null;
  });

  /** Payments on the canvas, newest first: the bottom strip. */
  protected readonly payments = computed(() =>
    this.data()
      .nodes.filter((n) => n.type === 'payment')
      .sort((a, b) => (b.at ?? '').localeCompare(a.at ?? '')),
  );
  protected readonly counts = computed(() => {
    const d = this.data();
    return { entities: d.nodes.length, links: d.edges.length };
  });

  constructor() {
    queueMicrotask(() => {
      const kind = this.kind()?.toUpperCase() as GraphKind | undefined;
      const key = this.key();
      if (kind && this.kinds.some((k) => k.key === kind) && key) {
        this.formKind.set(kind);
        this.formKey.set(key);
        this.start();
      }
    });
  }

  protected entityLabel(type: GraphNode['type']): string {
    return ENTITY_LOOK[type].label;
  }

  protected start(): void {
    const key = this.formKey().trim();
    if (!key) {
      return;
    }
    this.data.set(EMPTY);
    this.selection.set(null);
    this.started.set(true);
    void this.router.navigate([], {
      queryParams: { kind: this.formKind(), key },
      replaceUrl: true,
    });
    this.fetch(this.formKind(), key);
  }

  protected expand(n: GraphNode): void {
    const q = expandQuery(n);
    if (q) {
      this.fetch(q.kind, q.key);
    }
  }

  protected show(n: GraphNode): void {
    this.graphView()?.focus(n.id);
  }

  private fetch(kind: GraphKind, key: string): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.graph(kind, key).subscribe({
      next: (g) => {
        this.loading.set(false);
        this.truncated.set(this.truncated() || g.truncated);
        this.data.set(merge(this.data(), g));
        if (g.nodes.length) {
          queueMicrotask(() => this.graphView()?.focus(g.focus));
        }
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(problemMessage(e));
      },
    });
  }
}
