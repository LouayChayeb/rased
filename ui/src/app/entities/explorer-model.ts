import { ApiGraph, GraphKind } from '../console/console-api';
import { GraphData, GraphEdge, GraphNode } from '../graph/graph-model';
import { money, riskLevel } from '../shared/labels';

const L = {
  country: $localize`:@@case.country:Country`,
  amount: $localize`:@@case.amount2:Amount`,
  channel: $localize`:@@case.channel2:Channel`,
  received: $localize`:@@case.received:Received`,
  outcome: $localize`:@@payments.outcome:Outcome`,
  risk: $localize`:@@payments.risk:Risk`,
  list: $localize`:@@graph.fact.list:List version`,
  entry: $localize`:@@graph.fact.entry:Entry`,
  score: $localize`:@@graph.fact.score:Match score`,
  name: $localize`:@@graph.fact.name:Name`,
  account: $localize`:@@case.account:Account`,
  held: $localize`:@@payments.held:Held`,
  passed: $localize`:@@payments.passed:Passed`,
};

/** One API node as the graph component draws it; facts are only the fields the API sent. */
export function toNode(n: ApiGraph['nodes'][number]): GraphNode {
  const p = n.props;
  switch (n.type) {
    case 'payment':
      return {
        id: n.id,
        type: 'payment',
        label: n.label,
        sublabel: `${money(p['amount'])} ${p['currency']}`,
        at: p['receivedAt'],
        risk: p['outcome'] === 'HOLD' ? riskLevel(p['riskScore']) : null,
        facts: [
          { label: L.amount, value: `${money(p['amount'])} ${p['currency']}` },
          { label: L.channel, value: p['channel'] },
          { label: L.received, value: new Date(p['receivedAt']).toLocaleString() },
          ...(p['outcome']
            ? [
                { label: L.outcome, value: p['outcome'] === 'HOLD' ? L.held : L.passed },
                { label: L.risk, value: p['riskScore'] },
              ]
            : []),
        ],
      };
    case 'listed':
      return {
        id: n.id,
        type: 'listed',
        label: n.label,
        sublabel: p['entryRef'],
        risk: riskLevel(p['finalScore']),
        facts: [
          { label: L.name, value: n.label, dir: 'auto' },
          { label: L.list, value: p['listVersion'], mono: true },
          { label: L.entry, value: p['entryRef'], mono: true },
          { label: L.score, value: p['finalScore'] },
        ],
      };
    case 'party':
      return {
        id: n.id,
        type: 'party',
        label: n.label,
        facts: [
          { label: L.name, value: n.label, dir: 'auto' },
          { label: L.country, value: p['country'] },
        ],
      };
    case 'account':
      return {
        id: n.id,
        type: 'account',
        label: n.label,
        facts: [
          { label: L.account, value: n.label, mono: true },
          { label: L.country, value: p['country'] },
        ],
      };
    default:
      return {
        id: n.id,
        type: 'country',
        label: n.label,
        facts: [{ label: L.country, value: n.label }],
      };
  }
}

export function toEdge(e: ApiGraph['edges'][number]): GraphEdge {
  return { ...e, weak: e.relation === 'SCORED_AGAINST' };
}

/** Adds what a new answer brings; nodes and edges already drawn stay as they are. */
export function merge(into: GraphData, g: ApiGraph): GraphData {
  const nodes = new Map(into.nodes.map((n) => [n.id, n]));
  const edges = new Map(into.edges.map((e) => [e.id, e]));
  g.nodes.forEach((n) => nodes.has(n.id) || nodes.set(n.id, toNode(n)));
  g.edges.forEach((e) => edges.has(e.id) || edges.set(e.id, toEdge(e)));
  return { nodes: [...nodes.values()], edges: [...edges.values()] };
}

/** How to ask for a node's neighbours, if it has any to ask for. */
export function expandQuery(n: GraphNode): { kind: GraphKind; key: string } | null {
  switch (n.type) {
    case 'party':
      return { kind: 'PARTY', key: n.label };
    case 'account':
      return { kind: 'ACCOUNT', key: n.label };
    case 'payment':
      return { kind: 'PAYMENT', key: n.id.slice('payment:'.length) };
    default:
      return null;
  }
}
