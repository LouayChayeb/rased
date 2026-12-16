import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import type { Core, ElementDefinition, StylesheetJson } from 'cytoscape';
import { Icon, iconPath } from '../shared/icon';
import { ENTITY_LOOK, EntityType, GraphData, GraphEdge, GraphNode, REL } from './graph-model';

export type GraphSelection =
  { kind: 'node'; node: GraphNode } | { kind: 'edge'; edge: GraphEdge } | null;

const RING: Record<string, number> = { payment: 3, party: 2, account: 1, listed: 1, country: 0 };

const LAYOUTS = {
  flow: { name: 'preset', animate: false, padding: 40, fit: true },
  force: {
    name: 'cose',
    animate: false,
    randomize: false,
    nodeDimensionsIncludeLabels: true,
    nodeRepulsion: () => 14000,
    idealEdgeLength: () => 80,
    nodeOverlap: 40,
    componentSpacing: 80,
    padding: 56,
  },
  // the payment in the middle, the parties around it, then what each party touches
  circle: {
    name: 'concentric',
    animate: false,
    padding: 40,
    minNodeSpacing: 36,
    nodeDimensionsIncludeLabels: true,
    concentric: (n: { data: (k: string) => string }) => RING[n.data('type')] ?? 0,
    levelWidth: () => 1,
  },
  tree: {
    name: 'breadthfirst',
    animate: false,
    padding: 56,
    directed: true,
    spacingFactor: 1.3,
    nodeDimensionsIncludeLabels: true,
  },
} as const;
export type LayoutName = keyof typeof LAYOUTS;

function iconUri(type: EntityType): string {
  const look = ENTITY_LOOK[type];
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="${look.color}" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="${iconPath(look.icon)}"/></svg>`;
  return 'data:image/svg+xml;utf8,' + encodeURIComponent(svg);
}

/**
 * The graph canvas (Cytoscape.js, loaded only on screens that show a graph). It draws what it is
 * given and reports what the user selects; building the data is the caller's job (see
 * graph-model.ts). Drag nodes, scroll to zoom, drag the background to pan; the toolbar zooms,
 * fits, re-lays out, filters by type and finds by name. Selecting a node dims everything that is
 * not connected to it.
 */
@Component({
  selector: 'app-entity-graph',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  templateUrl: './entity-graph.html',
  styleUrl: './entity-graph.scss',
})
export class EntityGraph {
  readonly data = input.required<GraphData>();
  readonly selected = output<GraphSelection>();
  /** Double-click on a node: the caller may load its neighbours. */
  readonly expand = output<GraphNode>();

  private readonly host = viewChild.required<ElementRef<HTMLDivElement>>('canvas');
  private cy: Core | null = null;
  protected readonly ready = signal(false);
  protected readonly failed = signal(false);
  protected readonly layout = signal<LayoutName>('flow');
  protected readonly hidden = signal<ReadonlySet<EntityType>>(new Set());
  protected readonly query = signal('');
  protected readonly types = computed(() => {
    const present = new Set(this.data().nodes.map((n) => n.type));
    return (Object.keys(ENTITY_LOOK) as EntityType[])
      .filter((t) => present.has(t))
      .map((t) => ({
        type: t,
        ...ENTITY_LOOK[t],
        count: this.data().nodes.filter((n) => n.type === t).length,
      }));
  });
  protected readonly layoutLabels: Record<LayoutName, string> = {
    flow: $localize`:@@graph.layout.flow:Money flow`,
    force: $localize`:@@graph.layout.force:Force`,
    circle: $localize`:@@graph.layout.circle:Concentric`,
    tree: $localize`:@@graph.layout.tree:Hierarchy`,
  };
  protected readonly layoutNames = Object.keys(LAYOUTS) as LayoutName[];

  constructor() {
    afterNextRender(() => void this.init());
    effect(() => {
      const data = this.data();
      if (this.ready()) {
        this.draw(data);
      }
    });
    effect(() => {
      const hidden = this.hidden();
      this.cy?.nodes().forEach((n) => {
        n.style('display', hidden.has(n.data('type')) ? 'none' : 'element');
      });
    });
    effect(() => {
      const q = this.query().trim().toLowerCase();
      const cy = this.cy;
      if (!cy) {
        return;
      }
      cy.nodes().removeClass('found');
      if (q) {
        const found = cy.nodes().filter((n) => String(n.data('search')).includes(q));
        found.addClass('found');
        if (found.nonempty()) {
          cy.animate({ fit: { eles: found, padding: 80 } }, { duration: 250 });
        }
      }
    });
    inject(DestroyRef).onDestroy(() => this.cy?.destroy());
  }

  protected zoom(by: number): void {
    const cy = this.cy;
    if (cy) {
      cy.zoom({
        level: cy.zoom() * by,
        renderedPosition: { x: cy.width() / 2, y: cy.height() / 2 },
      });
    }
  }

  protected fit(): void {
    this.cy?.animate(
      { fit: { eles: this.cy.elements(':visible'), padding: 40 } },
      { duration: 200 },
    );
  }

  protected relayout(name: LayoutName = this.layout()): void {
    this.layout.set(name);
    const options =
      name === 'flow'
        ? { ...LAYOUTS.flow, positions: flowPositions(this.data()) }
        : { ...LAYOUTS[name] };
    this.cy?.layout(options as never).run();
  }

  protected toggleType(type: EntityType): void {
    this.hidden.update((h) => {
      const next = new Set(h);
      if (next.has(type)) {
        next.delete(type);
      } else {
        next.add(type);
      }
      return next;
    });
  }

  private async init(): Promise<void> {
    try {
      const cytoscape = (await import('cytoscape')).default;
      this.cy = cytoscape({
        container: this.host().nativeElement,
        style: STYLE,
        minZoom: 0.15,
        maxZoom: 3,
        wheelSensitivity: 0.25,
        boxSelectionEnabled: false,
      });
      this.cy.on('tap', 'node', (e) => this.focus(e.target.id()));
      this.cy.on('tap', 'edge', (e) => {
        const edge = this.data().edges.find((x) => x.id === e.target.id());
        this.cy?.elements().removeClass('dim');
        this.selected.emit(edge ? { kind: 'edge', edge } : null);
      });
      this.cy.on('tap', (e) => {
        if (e.target === this.cy) {
          this.cy?.elements().removeClass('dim near');
          this.selected.emit(null);
        }
      });
      this.cy.on('dbltap', 'node', (e) => {
        const node = this.data().nodes.find((n) => n.id === e.target.id());
        if (node) {
          this.expand.emit(node);
        }
      });
      this.ready.set(true);
    } catch {
      this.failed.set(true);
    }
  }

  /** Selects a node from outside (a list, a search result). */
  focus(id: string): void {
    const cy = this.cy;
    const target = cy?.getElementById(id);
    if (!cy || !target || target.empty()) {
      return;
    }
    cy.elements().unselect();
    target.select();
    const near = target.closedNeighborhood();
    cy.elements().addClass('dim');
    near.removeClass('dim');
    cy.edges().removeClass('near');
    target.connectedEdges().addClass('near');
    const node = this.data().nodes.find((n) => n.id === id);
    this.selected.emit(node ? { kind: 'node', node } : null);
  }

  private draw(data: GraphData): void {
    const cy = this.cy;
    if (!cy) {
      return;
    }
    const before = new Set(cy.nodes().map((n) => n.id()));
    const els: ElementDefinition[] = [
      ...data.nodes.map((n) => ({
        group: 'nodes' as const,
        data: {
          id: n.id,
          type: n.type,
          label: n.sublabel ? `${n.label}\n${n.sublabel}` : n.label,
          risk: n.risk ?? 'none',
          icon: iconUri(n.type),
          color: ENTITY_LOOK[n.type].color,
          search: `${n.label} ${n.sublabel ?? ''}`.toLowerCase(),
        },
      })),
      ...data.edges.map((e) => ({
        group: 'edges' as const,
        data: {
          id: e.id,
          source: e.source,
          target: e.target,
          label: e.relation,
          text: e.relation.toLowerCase().replaceAll('_', ' '),
          weak: e.weak ? 'yes' : 'no',
        },
      })),
    ];
    cy.batch(() => {
      cy.elements().remove();
      cy.add(els);
    });
    const grew = data.nodes.some((n) => !before.has(n.id));
    if (grew || before.size === 0) {
      this.relayout();
      cy.fit(undefined, 56);
    }
  }
}

/**
 * Reads like the payment itself: payer on the left, the payment in the middle, payee on the
 * right, each account between its owner and the payment, and what else a party touches
 * (list entries above it, its country below). Anything else goes underneath.
 */
function flowPositions(data: GraphData): Record<string, { x: number; y: number }> {
  const pos: Record<string, { x: number; y: number }> = {};
  const payments = new Set(data.nodes.filter((n) => n.type === 'payment').map((n) => n.id));
  [...payments].forEach((id, i) => (pos[id] = { x: 0, y: i * 120 }));
  const rows = new Map<number, number>();
  for (const party of data.nodes.filter((n) => n.type === 'party')) {
    const owned = data.edges
      .filter((e) => e.source === party.id && e.relation === REL.owns)
      .map((e) => e.target);
    const flow = data.edges.find(
      (e) => owned.includes(e.source) || (owned.includes(e.target) && payments.has(e.source)),
    )?.relation;
    const side = flow === REL.sent ? -1 : flow === REL.received ? 1 : 0;
    const row = rows.get(side) ?? 0;
    rows.set(side, row + 1);
    const y = side === 0 ? 330 + row * 200 : row * 440;
    const dir = side === 0 ? 1 : side;
    pos[party.id] = { x: side * 260, y };
    owned.forEach((id, i) => (pos[id] = { x: side * 130, y: y + i * 90 }));
    const around = data.edges
      .filter((e) => e.source === party.id || e.target === party.id)
      .map((e) => (e.source === party.id ? e.target : e.source))
      .filter((id) => !pos[id] && !payments.has(id));
    // list entries stacked above the party, everything else (its country) below
    const listed = new Set(data.nodes.filter((n) => n.type === 'listed').map((n) => n.id));
    let up = 0;
    let down = 0;
    for (const id of around) {
      const step = listed.has(id) ? -++up : ++down;
      // fanned outwards, so a line to the second entry doesn't run behind the first
      const fan = (Math.abs(step) - 1) * 110 * dir;
      pos[id] = { x: side * 260 + (side === 0 ? dir * 130 : 0) + fan, y: y + step * 100 };
    }
  }
  let spare = 0;
  for (const n of data.nodes) {
    pos[n.id] ??= { x: spare++ * 140, y: 520 };
  }
  return pos;
}

const STYLE: StylesheetJson = [
  {
    selector: 'node',
    style: {
      shape: 'round-rectangle',
      width: 38,
      height: 38,
      'background-color': '#1c1c1c',
      'background-image': 'data(icon)',
      'background-width': '55%',
      'background-height': '55%',
      'border-width': 1.5,
      'border-color': 'data(color)',
      label: 'data(label)',
      color: '#d6d6d6',
      'font-family': 'Inter Variable, Inter, system-ui, sans-serif',
      'font-size': 10,
      'text-wrap': 'wrap',
      'text-max-width': '140px',
      'text-valign': 'bottom',
      'text-margin-y': 6,
      'text-background-color': '#101010',
      'text-background-opacity': 0.85,
      'text-background-padding': '2px',
      'text-background-shape': 'roundrectangle',
    },
  },
  { selector: 'node[type = "party"]', style: { shape: 'ellipse', width: 44, height: 44 } },
  { selector: 'node[type = "payment"]', style: { shape: 'diamond', width: 44, height: 44 } },
  { selector: 'node[type = "listed"]', style: { shape: 'octagon', 'background-color': '#2a1717' } },
  { selector: 'node[type = "country"]', style: { width: 30, height: 30 } },
  {
    selector: 'node[risk = "critical"], node[risk = "high"]',
    style: { 'border-width': 2.5, 'border-color': '#ef5350' },
  },
  {
    selector: 'node:selected',
    style: { 'border-width': 3, 'border-color': '#3987e8', 'overlay-opacity': 0 },
  },
  { selector: 'node.found', style: { 'border-width': 3, 'border-color': '#20b89a' } },
  { selector: 'node:active', style: { 'overlay-opacity': 0.06, 'overlay-color': '#ffffff' } },
  {
    selector: 'edge',
    style: {
      width: 1.2,
      'line-color': '#3a3a3a',
      'target-arrow-color': '#3a3a3a',
      'target-arrow-shape': 'triangle',
      'arrow-scale': 0.8,
      'curve-style': 'bezier',
      // relation names only on the edges of the selected node, so the picture stays readable
      label: '',
      'font-size': 9,
      'font-family': 'Inter Variable, Inter, system-ui, sans-serif',
      color: '#8a8a8a',
      'text-rotation': 'autorotate',
      'text-background-color': '#101010',
      'text-background-opacity': 1,
      'text-background-padding': '1px',
    },
  },
  {
    selector: 'edge[label = "MATCHED_SANCTIONS_ENTITY"]',
    style: {
      'line-color': '#ef5350',
      'target-arrow-color': '#ef5350',
      width: 1.8,
      color: '#ef8a88',
    },
  },
  { selector: 'edge[weak = "yes"]', style: { 'line-style': 'dashed' } },
  { selector: 'edge.near, edge:selected', style: { label: 'data(text)', color: '#cfcfcf' } },
  {
    selector: 'edge:selected',
    style: {
      'line-color': '#3987e8',
      'target-arrow-color': '#3987e8',
      width: 2.4,
      color: '#eaeaea',
    },
  },
  { selector: '.dim', style: { opacity: 0.18 } },
];
