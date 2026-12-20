import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { CaseDetail, CasesApi, PartyDetail } from '../alerts/cases-api';
import { AssistantPanel } from '../assistant/assistant-panel';
import { EntityGraph, GraphSelection } from '../graph/entity-graph';
import { caseToGraph, ENTITY_LOOK, EntityType } from '../graph/graph-model';
import { Meter, ReasonChip, RiskIndicator, StatusChip } from '../shared/bits';
import { Icon, IconName } from '../shared/icon';
import { Look, ruleLook } from '../shared/labels';
import { StateView, Timeline } from '../shared/ui';
import { CaseActions } from './case-actions';
import { caseHistory } from './case-history';

const ARABIC = /\p{Script=Arabic}/u;

type View = 'graph' | 'payment' | 'evidence' | 'timeline' | 'assistant';

/**
 * Case investigation (US-16, FR-CAS-05), three panels and a timeline:
 * - left, the context: payment, both parties (name as written, right to left for Arabic, next to
 *   its Latin form; the full account only here, FR-CAS-07);
 * - centre, a canvas that switches between the entity graph, the payment, the full evidence
 *   table and the detailed timeline;
 * - right, why it matched (name as sent, normalized, listed name, tokens, each method's score,
 *   birth-year and nationality adjustments, list version), the versions used, and the decision;
 * - bottom, everything that happened, in local time.
 */
/** How each name matcher compares, in words a reviewer knows. */
const MATCHER_LABEL: Record<string, string> = {
  JARO_WINKLER: $localize`:@@matcher.jw:Spelling`,
  TOKEN_SET: $localize`:@@matcher.tokens:Same words`,
  DOUBLE_METAPHONE: $localize`:@@matcher.phonetic:Sounds alike`,
};

@Component({
  selector: 'app-case-detail',
  imports: [
    AssistantPanel,
    DatePipe,
    DecimalPipe,
    RouterLink,
    CaseActions,
    EntityGraph,
    Icon,
    Meter,
    ReasonChip,
    RiskIndicator,
    StateView,
    StatusChip,
    Timeline,
  ],
  templateUrl: './case-detail.html',
  styleUrl: './case-detail.scss',
})
export class CaseDetailPage {
  private readonly api = inject(CasesApi);

  /** From the route `cases/:caseId`. */
  readonly caseId = input.required<string>();

  protected readonly detail = rxResource({
    params: () => this.caseId(),
    stream: ({ params }) => this.api.detail(params),
  });

  protected readonly graph = computed(() => {
    const c = this.detail.hasValue() ? this.detail.value() : undefined;
    return c ? caseToGraph(c) : { nodes: [], edges: [] };
  });
  protected readonly history = computed(() => {
    const c = this.detail.hasValue() ? this.detail.value() : undefined;
    return c ? caseHistory(c) : [];
  });
  protected readonly selection = signal<GraphSelection>(null);
  protected readonly view = signal<View>('graph');
  protected readonly tabs: readonly { key: View; label: string; icon: IconName }[] = [
    { key: 'graph', label: $localize`:@@case.tab.graph:Entity graph`, icon: 'network' },
    { key: 'payment', label: $localize`:@@case.tab.payment:Transactions`, icon: 'arrows' },
    { key: 'evidence', label: $localize`:@@case.tab.evidence:Screening evidence`, icon: 'scale' },
    { key: 'timeline', label: $localize`:@@case.tab.timeline:Timeline`, icon: 'clock' },
    { key: 'assistant', label: $localize`:@@case.tab.assistant:AI`, icon: 'sparkles' },
  ];

  protected readonly payerLabel = $localize`:@@case.payerLower:payer`;
  protected readonly payeeLabel = $localize`:@@case.payeeLower:payee`;

  private readonly adjustments: Record<string, string> = {
    BIRTH_YEAR_MATCH: $localize`:@@adj.birthMatch:Birth year`,
    BIRTH_YEAR_DIFFERS: $localize`:@@adj.birthDiffers:Birth year`,
    NATIONALITY_MATCH: $localize`:@@adj.natMatch:Nationality`,
    NATIONALITY_DIFFERS: $localize`:@@adj.natDiffers:Nationality`,
    PARTIAL_NAME: $localize`:@@adj.partialName:Partial name`,
    COMMON_WORDS_ONLY: $localize`:@@adj.commonWords:Only common names`,
  };

  protected adjustmentLabel(kind: string): string {
    return this.adjustments[kind] ?? kind;
  }

  protected entityLabel(type: EntityType): string {
    return ENTITY_LOOK[type].label;
  }

  protected parties(c: CaseDetail): { role: 'DEBTOR' | 'CREDITOR'; party: PartyDetail }[] {
    return c.payment
      ? [
          { role: 'DEBTOR', party: c.payment.debtor },
          { role: 'CREDITOR', party: c.payment.creditor },
        ]
      : [];
  }

  protected partyOf(c: CaseDetail, role: 'DEBTOR' | 'CREDITOR'): PartyDetail | undefined {
    return role === 'DEBTOR' ? c.payment?.debtor : c.payment?.creditor;
  }

  protected hits(c: CaseDetail) {
    return c.evidence.filter((e) => e.hit);
  }

  protected rule(rule: string): Look {
    return ruleLook(rule);
  }

  protected lang(name: string): string | null {
    return ARABIC.test(name) ? 'ar' : null;
  }

  /** The Latin form only when it says something the name as written doesn't. */
  protected showLatin(p: PartyDetail): boolean {
    return p.nameLatin.length > 0 && p.nameLatin !== p.name;
  }

  /** A party that a list entry matched is marked. */
  protected flagged(c: CaseDetail, role: string): boolean {
    return c.evidence.some((e) => e.hit && e.party === role) || c.listMatch?.party === role;
  }

  protected scores(record: Readonly<Record<string, string>>): { name: string; score: string }[] {
    return Object.entries(record).map(([name, score]) => ({
      name: MATCHER_LABEL[name] ?? name,
      score,
    }));
  }
}
