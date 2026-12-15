import { DatePipe } from '@angular/common';
import { Component, computed, inject, input } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { CaseActionKind, CaseDetail, CasesApi, PartyDetail } from '../alerts/cases-api';
import { Meter, ReasonChip, StatusPill } from '../ui/chips';
import { Icon, IconName } from '../ui/icon';
import { riskLevel, statusLook, Tone } from '../ui/labels';

const ARABIC = /\p{Script=Arabic}/u;

type StepState = 'done' | 'current' | 'todo' | 'skipped';

interface LifeStep {
  readonly key: string;
  readonly label: string;
  readonly icon: IconName;
  readonly state: StepState;
  readonly tone: Tone | null;
}

/**
 * The case screen (US-16, FR-CAS-05): where the case is in its life, the money flow between the
 * two parties, why it was held, the evidence for every scored list entry, the versions used, and
 * the case's history. Names in Arabic script are shown right to left (`dir="auto"`, `lang="ar"`)
 * inside `<bdi>`, so they never scramble the left-to-right text around them.
 */
@Component({
  selector: 'app-case-detail',
  imports: [DatePipe, RouterLink, Icon, Meter, ReasonChip, StatusPill],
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

  protected readonly payerLabel = $localize`:@@case.payerLower:payer`;
  protected readonly payeeLabel = $localize`:@@case.payeeLower:payee`;
  protected readonly approvedLabel = $localize`:@@case.approved:Approved`;
  protected readonly rejectedLabel = $localize`:@@case.rejected:Rejected`;
  protected readonly latinTitle = $localize`:@@case.latin:In Latin letters`;
  protected readonly birthYearTitle = $localize`:@@case.birthYear:Birth year`;
  protected readonly nationalityTitle = $localize`:@@case.nationality:Nationality`;
  protected readonly tokensTitle = $localize`:@@case.tokens:Words that matched`;

  protected readonly level = riskLevel;

  private readonly ruleLabels: Record<string, string> = {
    VELOCITY: $localize`:@@case.rule.velocity:Too many payments or too much money in a short time`,
    STRUCTURING: $localize`:@@case.rule.structuring:Payments split just under a reporting limit`,
    NEW_HIGH_RISK_COUNTRY: $localize`:@@case.rule.country:First payment to a high-risk country`,
    ANOMALY: $localize`:@@case.rule.anomaly:Unusual for this customer (anomaly model)`,
  };

  private readonly ruleIcons: Record<string, IconName> = {
    VELOCITY: 'zap',
    STRUCTURING: 'layers',
    NEW_HIGH_RISK_COUNTRY: 'globe',
    ANOMALY: 'sparkle',
  };

  private readonly actionLabels: Record<CaseActionKind, string> = {
    CLEAR: $localize`:@@case.action.clear:Clear`,
    ESCALATE: $localize`:@@case.action.escalate:Escalate`,
  };

  /** Received → screened → held → review → second approval → outcome. */
  protected readonly steps = computed<readonly LifeStep[]>(() => {
    const c = this.detail.hasValue() ? this.detail.value() : null;
    if (!c) {
      return [];
    }
    const closed = ['CLEARED', 'ESCALATED', 'REPORT_DRAFTED'].includes(c.status);
    const at = c.status === 'PENDING_APPROVAL' ? 4 : closed ? 6 : 3;
    const state = (i: number): StepState => (i < at ? 'done' : i === at ? 'current' : 'todo');
    const outcome = statusLook(closed ? c.status : 'CLEARED');
    return [
      { key: 'in', label: $localize`:@@case.step.in:Received`, icon: 'payment' },
      { key: 'screen', label: $localize`:@@case.step.screen:Screened`, icon: 'scan' },
      { key: 'hold', label: $localize`:@@case.step.hold:Held`, icon: 'pause' },
      { key: 'review', label: $localize`:@@case.step.review:Analyst review`, icon: 'inbox' },
      { key: 'second', label: $localize`:@@case.step.second:2nd approval`, icon: 'users' },
      {
        key: 'out',
        label: closed ? outcome.label : $localize`:@@case.step.outcome:Outcome`,
        icon: closed ? outcome.icon : 'checkCheck',
      },
    ].map((s, i) => ({
      ...s,
      icon: s.icon as IconName,
      state: s.key === 'second' && closed && c.approvals.length === 0 ? 'skipped' : state(i),
      tone: s.key === 'out' && closed ? outcome.tone : null,
    }));
  });

  protected ruleLabel(rule: string): string {
    return this.ruleLabels[rule] ?? rule;
  }

  protected ruleIcon(rule: string): IconName {
    return this.ruleIcons[rule] ?? 'activity';
  }

  protected actionLabel(action: CaseActionKind): string {
    return this.actionLabels[action] ?? action;
  }

  /** A party whose name matched a list entry, or that a list update found. */
  protected flagged(c: CaseDetail, role: string): boolean {
    return c.evidence.some((e) => e.hit && e.party === role) || c.listMatch?.party === role;
  }

  protected lang(name: string): string | null {
    return ARABIC.test(name) ? 'ar' : null;
  }

  /** The Latin form only when it says something the name as written doesn't. */
  protected showLatin(p: PartyDetail): boolean {
    return p.nameLatin.length > 0 && p.nameLatin !== p.name;
  }

  protected scores(record: Readonly<Record<string, string>>): { name: string; score: string }[] {
    return Object.entries(record).map(([name, score]) => ({ name, score }));
  }
}
