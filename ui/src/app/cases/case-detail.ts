import { DatePipe } from '@angular/common';
import { Component, inject, input } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { CasesApi, PartyDetail } from '../alerts/cases-api';

const ARABIC = /\p{Script=Arabic}/u;

/**
 * The case screen (US-16, FR-CAS-05): the payment, each party's name as written and in Latin
 * letters, why it was held, the evidence for every scored list entry, the versions used, and the
 * case's history. Names in Arabic script are shown right to left (`dir="auto"`, `lang="ar"`)
 * inside `<bdi>`, so they never scramble the left-to-right text around them.
 */
@Component({
  selector: 'app-case-detail',
  imports: [DatePipe, RouterLink],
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

  private readonly ruleLabels: Record<string, string> = {
    VELOCITY: $localize`:@@case.rule.velocity:Too many payments or too much money in a short time`,
    STRUCTURING: $localize`:@@case.rule.structuring:Payments split just under a reporting limit`,
    NEW_HIGH_RISK_COUNTRY: $localize`:@@case.rule.country:First payment to a high-risk country`,
    ANOMALY: $localize`:@@case.rule.anomaly:Unusual for this customer (anomaly model)`,
  };

  protected ruleLabel(rule: string): string {
    return this.ruleLabels[rule] ?? rule;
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
