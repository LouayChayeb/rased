import { ApiGraph } from '../console/console-api';
import { expandQuery, merge } from './explorer-model';

const graph: ApiGraph = {
  focus: 'party:acme',
  truncated: false,
  nodes: [
    { id: 'party:acme', type: 'party', label: 'Acme', props: { country: 'TN' } },
    {
      id: 'account:TN59 •••• 1234',
      type: 'account',
      label: 'TN59 •••• 1234',
      props: { country: 'TN' },
    },
    {
      id: 'payment:7d0c0a63-0000-4000-8000-000000000001',
      type: 'payment',
      label: 'E2E-1',
      props: {
        amount: '1200',
        currency: 'EUR',
        channel: 'SEPA',
        receivedAt: '2026-12-14T10:00:00Z',
        outcome: 'HOLD',
        riskScore: '0.91',
      },
    },
    {
      id: 'listed:OFAC_SDN#3:123',
      type: 'listed',
      label: 'ACME TRADING',
      props: { listVersion: 'OFAC_SDN#3', entryRef: '123', finalScore: '0.42' },
    },
  ],
  edges: [
    { id: 'e1', source: 'party:acme', target: 'account:TN59 •••• 1234', relation: 'OWNS_ACCOUNT' },
    { id: 'e2', source: 'party:acme', target: 'listed:OFAC_SDN#3:123', relation: 'SCORED_AGAINST' },
  ],
};

describe('explorer model', () => {
  it('turns API nodes into drawn nodes with only the facts sent', () => {
    const g = merge({ nodes: [], edges: [] }, graph);
    const pay = g.nodes.find((n) => n.type === 'payment')!;

    expect(pay.at).toBe('2026-12-14T10:00:00Z');
    expect(pay.risk).toBe('high');
    expect(pay.sublabel).toContain('EUR');
    expect(g.edges.find((e) => e.id === 'e2')?.weak).toBe(true);
    expect(g.edges.find((e) => e.id === 'e1')?.weak).toBe(false);
  });

  it('keeps what is already drawn when merging a second answer', () => {
    const first = merge({ nodes: [], edges: [] }, graph);
    const again = merge(first, { ...graph, nodes: graph.nodes.slice(0, 1), edges: [] });

    expect(again.nodes).toHaveLength(4);
    expect(again.nodes[0]).toBe(first.nodes[0]);
  });

  it('expands parties, accounts and payments, not list entries', () => {
    const g = merge({ nodes: [], edges: [] }, graph);
    const by = (t: string) => g.nodes.find((n) => n.type === t)!;

    expect(expandQuery(by('party'))).toEqual({ kind: 'PARTY', key: 'Acme' });
    expect(expandQuery(by('account'))).toEqual({ kind: 'ACCOUNT', key: 'TN59 •••• 1234' });
    expect(expandQuery(by('payment'))).toEqual({
      kind: 'PAYMENT',
      key: '7d0c0a63-0000-4000-8000-000000000001',
    });
    expect(expandQuery(by('listed'))).toBeNull();
  });
});
