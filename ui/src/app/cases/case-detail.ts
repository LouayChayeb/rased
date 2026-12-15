import { DatePipe } from '@angular/common';
import { Component, inject, input, LOCALE_ID } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { CaseActionKind, CaseDetail, CasesApi, PartyDetail } from '../alerts/cases-api';
import { AgoPipe, timeAgo } from '../shared/ago';
import { Meter, ReasonChip, RiskRing, StatusChip } from '../shared/bits';
import { Icon, IconName } from '../shared/icon';
import { Look, ruleLook, statusLook, Tone } from '../shared/labels';

const ARABIC = /\p{Script=Arabic}/u;
const FINAL = ['CLEARED', 'ESCALATED', 'REPORT_DRAFTED'];

type StepState = 'done' | 'current' | 'upcoming' | 'skipped';

interface Step {
  readonly key: string;
  readonly icon: IconName;
  readonly label: string;
  readonly detail?: string;
  readonly state: StepState;
  readonly tone: Tone;
}

/**
 * The case screen (US-16, FR-CAS-05). The top strip shows where the case is on its way (received,
 * screened, held, analyst, second person, outcome), so nobody needs to read to know what happens
 * next. Then the payment as payer → amount → payee, the evidence for every scored list entry as
 * bars, the versions used, and the history. Names in Arabic script are shown right to left
 * (`dir="auto"`, `lang="ar"`) inside `<bdi>`, so they never scramble the text around them.
 */
@Component({
  selector: 'app-case-detail',
  imports: [DatePipe, RouterLink, AgoPipe, Icon, Meter, ReasonChip, RiskRing, StatusChip],
  templateUrl: './case-detail.html',
  styleUrl: './case-detail.scss',
})
export class CaseDetailPage {
  private readonly api = inject(CasesApi);
  private readonly locale = inject(LOCALE_ID);

  /** From the route `cases/:caseId`. */
  readonly caseId = input.required<string>();

  protected readonly detail = rxResource({
    params: () => this.caseId(),
    stream: ({ params }) => this.api.detail(params),
  });

  protected readonly payerLabel = $localize`:@@case.payerLower:payer`;
  protected readonly payeeLabel = $localize`:@@case.payeeLower:payee`;
  protected readonly approveLabel = $localize`:@@case.approved:Approved`;
  protected readonly rejectLabel = $localize`:@@case.rejected:Rejected`;
  private readonly actionLabels: Record<CaseActionKind, string> = {
    CLEAR: $localize`:@@alerts.clear:Clear`,
    ESCALATE: $localize`:@@alerts.escalate:Escalate`,
  };

  protected actionLabel(action: CaseActionKind): string {
    return this.actionLabels[action] ?? action;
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

  /** A party that a list entry matched gets a red edge. */
  protected flagged(c: CaseDetail, role: string): boolean {
    return c.evidence.some((e) => e.hit && e.party === role) || c.listMatch?.party === role;
  }

  protected scores(record: Readonly<Record<string, string>>): { name: string; score: string }[] {
    return Object.entries(record).map(([name, score]) => ({ name, score }));
  }

  /** The steps every case goes through, and where this one is. */
  protected journey(c: CaseDetail): Step[] {
    const final = FINAL.includes(c.status);
    const pending = c.status === 'PENDING_APPROVAL';
    const decided = c.approvals.filter((a) => a.checker);
    const lastActor = c.actions.at(-1)?.actor;
    const outcome = statusLook(c.status);
    const received = c.payment?.receivedAt ?? c.openedAt;
    return [
      {
        key: 'received',
        icon: 'send',
        label: $localize`:@@flow.received:Payment`,
        detail: timeAgo(received, this.locale),
        state: 'done',
        tone: 'accent',
      },
      {
        key: 'screened',
        icon: 'radar',
        label: $localize`:@@flow.screened:Screened`,
        detail: c.decision?.listVersions.join(' · '),
        state: 'done',
        tone: 'accent',
      },
      {
        key: 'held',
        icon: 'pause',
        label: $localize`:@@flow.held:Held`,
        state: 'done',
        tone: 'warn',
      },
      {
        key: 'analyst',
        icon: 'user',
        label: $localize`:@@flow.reviewed:Analyst`,
        detail: lastActor,
        state: pending || final ? 'done' : 'current',
        tone: 'accent',
      },
      {
        key: 'second',
        icon: 'users',
        label: $localize`:@@flow.second:2nd person`,
        detail: pending
          ? undefined
          : final && decided.length > 0
            ? (decided.at(-1)?.checker ?? undefined)
            : undefined,
        state: pending
          ? 'current'
          : final && decided.length > 0
            ? 'done'
            : final
              ? 'skipped'
              : 'upcoming',
        tone: 'violet',
      },
      {
        key: 'outcome',
        icon: final ? outcome.icon : 'shield',
        label: final ? outcome.label : $localize`:@@flow.closed:Closed`,
        state: final ? 'done' : 'upcoming',
        tone: final ? outcome.tone : 'neutral',
      },
    ];
  }
}
