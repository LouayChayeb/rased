import { CaseDetail, PartyDetail } from '../alerts/cases-api';
import { IconName } from '../shared/icon';
import { money, riskLevel, RiskLevel } from '../shared/labels';

/** Kinds of things the graph can show. Each comes from a field the API really returns. */
export type EntityType = 'party' | 'account' | 'payment' | 'listed' | 'country';

export interface GraphNode {
  readonly id: string;
  readonly type: EntityType;
  readonly label: string;
  readonly sublabel?: string;
  readonly risk?: RiskLevel | null;
  /** When it happened (ISO), for payments: orders the explorer's payment strip. */
  readonly at?: string;
  /** Shown in the side panel, in this order. */
  readonly facts: readonly { label: string; value: string; mono?: boolean; dir?: 'auto' }[];
}

export interface GraphEdge {
  readonly id: string;
  readonly source: string;
  readonly target: string;
  /** Relationship name, as in the domain. */
  readonly relation: string;
  readonly detail?: string;
  /** A candidate that scored but is not a match is drawn dashed. */
  readonly weak?: boolean;
}

export interface GraphData {
  readonly nodes: readonly GraphNode[];
  readonly edges: readonly GraphEdge[];
}

export const ENTITY_LOOK: Record<EntityType, { label: string; icon: IconName; color: string }> = {
  party: { label: $localize`:@@graph.type.party:Customer / party`, icon: 'user', color: '#3987e8' },
  account: { label: $localize`:@@graph.type.account:Account`, icon: 'card', color: '#20b89a' },
  payment: { label: $localize`:@@graph.type.payment:Payment`, icon: 'arrows', color: '#a8a8a8' },
  listed: {
    label: $localize`:@@graph.type.listed:Sanctions-listed entity`,
    icon: 'shieldAlert',
    color: '#ef5350',
  },
  country: { label: $localize`:@@graph.type.country:Country`, icon: 'mapPin', color: '#8a8a8a' },
};

const L = {
  name: $localize`:@@graph.fact.name:Name`,
  latin: $localize`:@@graph.fact.latin:Latin letters`,
  country: $localize`:@@case.country:Country`,
  birthYear: $localize`:@@case.birthYear:Birth year`,
  nationality: $localize`:@@case.nationality:Nationality`,
  account: $localize`:@@case.account:Account`,
  amount: $localize`:@@case.amount2:Amount`,
  channel: $localize`:@@case.channel2:Channel`,
  reference: $localize`:@@case.reference:Reference`,
  received: $localize`:@@case.received:Received`,
  list: $localize`:@@graph.fact.list:List version`,
  entry: $localize`:@@graph.fact.entry:Entry`,
  score: $localize`:@@graph.fact.score:Match score`,
  role: $localize`:@@graph.fact.role:Role`,
  payer: $localize`:@@case.debtor:Payer`,
  payee: $localize`:@@case.creditor:Payee`,
};

/** Relationship names, the same on every graph. */
export const REL = {
  owns: 'OWNS_ACCOUNT',
  sent: 'INITIATED_TRANSACTION',
  received: 'RECEIVED_TRANSACTION',
  located: 'LOCATED_IN',
  matched: 'MATCHED_SANCTIONS_ENTITY',
  scored: 'SCORED_AGAINST',
} as const;

/** Builds the graph of one case: its payment, both parties, their accounts and countries, and
 * every list entry the screening scored against them. Nothing is added that the case API did
 * not return. Accounts are shown masked. */
export function caseToGraph(c: CaseDetail): GraphData {
  const nodes = new Map<string, GraphNode>();
  const edges: GraphEdge[] = [];
  const add = (n: GraphNode) => nodes.set(n.id, nodes.get(n.id) ?? n);
  const p = c.payment;
  if (!p) {
    return { nodes: [], edges: [] };
  }
  const paymentId = 'payment:' + c.paymentId;
  add({
    id: paymentId,
    type: 'payment',
    label: `${money(p.amount)} ${p.currency}`,
    sublabel: p.channel,
    risk: riskLevel(c.riskScore),
    facts: [
      { label: L.amount, value: `${money(p.amount)} ${p.currency}` },
      { label: L.channel, value: p.channel },
      { label: L.reference, value: p.endToEndId, mono: true },
      { label: L.received, value: new Date(p.receivedAt).toLocaleString() },
    ],
  });
  const partyIds: Record<'DEBTOR' | 'CREDITOR', string> = { DEBTOR: '', CREDITOR: '' };
  for (const [role, party] of [
    ['DEBTOR', p.debtor],
    ['CREDITOR', p.creditor],
  ] as const) {
    const id = partyNodeId(party);
    partyIds[role] = id;
    add(partyNode(id, party, role === 'DEBTOR' ? L.payer : L.payee));
    const acct = 'account:' + party.accountMasked;
    add({
      id: acct,
      type: 'account',
      label: party.accountMasked,
      facts: [{ label: L.account, value: party.accountMasked, mono: true }],
    });
    edges.push({ id: `${id}>${acct}`, source: id, target: acct, relation: REL.owns });
    if (role === 'DEBTOR') {
      edges.push({
        id: `${acct}>${paymentId}`,
        source: acct,
        target: paymentId,
        relation: REL.sent,
      });
    } else {
      edges.push({
        id: `${paymentId}>${acct}`,
        source: paymentId,
        target: acct,
        relation: REL.received,
      });
    }
    const country = 'country:' + party.country;
    add({
      id: country,
      type: 'country',
      label: party.country,
      facts: [{ label: L.country, value: party.country }],
    });
    edges.push({ id: `${id}>${country}`, source: id, target: country, relation: REL.located });
  }
  for (const e of c.evidence) {
    const id = `listed:${e.listVersion.split('#')[0]}:${e.entryRef}`;
    add({
      id,
      type: 'listed',
      label: e.matchedName,
      sublabel: e.entryRef,
      risk: e.hit ? riskLevel(e.finalScore) : null,
      facts: [
        { label: L.name, value: e.matchedName },
        { label: L.list, value: e.listVersion, mono: true },
        { label: L.entry, value: e.entryRef, mono: true },
      ],
    });
    const source = partyIds[e.party];
    edges.push({
      id: `${source}>${id}`,
      source,
      target: id,
      relation: e.hit ? REL.matched : REL.scored,
      detail: `${L.score}: ${e.finalScore}`,
      weak: !e.hit,
    });
  }
  return { nodes: [...nodes.values()], edges: dedupe(edges) };
}

function partyNodeId(p: PartyDetail): string {
  return `party:${p.name}|${p.accountMasked}`;
}

function partyNode(id: string, p: PartyDetail, role: string): GraphNode {
  const facts: GraphNode['facts'][number][] = [
    { label: L.role, value: role },
    { label: L.name, value: p.name, dir: 'auto' },
  ];
  if (p.nameLatin && p.nameLatin !== p.name) {
    facts.push({ label: L.latin, value: p.nameLatin });
  }
  facts.push({ label: L.country, value: p.country });
  if (p.birthYear) {
    facts.push({ label: L.birthYear, value: String(p.birthYear) });
  }
  if (p.nationality) {
    facts.push({ label: L.nationality, value: p.nationality });
  }
  facts.push({ label: L.account, value: p.accountMasked, mono: true });
  return {
    id,
    type: 'party',
    label: p.nameLatin && p.nameLatin !== p.name ? `${p.name} · ${p.nameLatin}` : p.name,
    sublabel: role,
    facts,
  };
}

function dedupe(edges: GraphEdge[]): GraphEdge[] {
  const seen = new Set<string>();
  return edges.filter((e) => (seen.has(e.id) ? false : (seen.add(e.id), true)));
}
