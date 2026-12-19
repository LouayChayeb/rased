import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { problemMessage } from '../alerts/problem-message';
import { CurrentUser } from '../auth/current-user';
import { Icon, IconName } from '../shared/icon';
import { Notifier } from '../shared/toasts';
import {
  AnswerPart,
  answerParts,
  AssistantAnswer,
  AssistantApi,
  AssistantCitation,
} from './assistant-api';

const KIND_ICON: Record<AssistantCitation['kind'], IconName> = {
  PAYMENT: 'card',
  EVIDENCE: 'scale',
  POLICY: 'shieldCheck',
};

/**
 * The AI assistant on the case screen (US-20, US-21): explains the hold with numbered sources,
 * and drafts a report for an escalated case. Everything the model wrote is shown with normal
 * text binding, so it can never run as HTML (AC-US-20.5). It never acts on the case; only the
 * analyst's own "Save draft" stores anything.
 */
@Component({
  selector: 'app-assistant-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, Icon],
  templateUrl: './assistant-panel.html',
  styleUrl: './assistant-panel.scss',
})
export class AssistantPanel {
  private readonly api = inject(AssistantApi);
  private readonly notifier = inject(Notifier);
  private readonly user = inject(CurrentUser);

  readonly caseId = input.required<string>();
  readonly status = input.required<string>();
  /** The case changed (report saved); the page reloads it. */
  readonly changed = output<void>();

  protected question = '';
  protected readonly asking = signal(false);
  protected readonly answer = signal<AssistantAnswer | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly focused = signal<number | null>(null);

  protected readonly drafting = signal(false);
  protected readonly saving = signal(false);
  protected readonly draft = signal<string | null>(null);
  protected readonly draftModel = signal<string | null>(null);
  protected readonly savedAt = signal<string | null>(null);
  protected readonly draftError = signal<string | null>(null);

  protected readonly parts = computed<AnswerPart[]>(() => {
    const a = this.answer();
    return a && !a.dontKnow ? answerParts(a.answer) : [];
  });

  /** A report can be drafted once the escalation is approved, by an analyst. */
  protected readonly canDraft = computed(
    () => ['ESCALATED', 'REPORT_DRAFTED'].includes(this.status()) && this.user.hasRole('analyst'),
  );

  protected readonly suggestions = [
    $localize`:@@assistant.q.why:Why was this held?`,
    $localize`:@@assistant.q.rule:Which rule applies?`,
    $localize`:@@assistant.q.next:What should I check?`,
  ];

  constructor() {
    // A saved draft is loaded when the case has one.
    effect(() => {
      if (this.status() === 'REPORT_DRAFTED' && this.draft() === null) {
        this.api.reportDraft(this.caseId()).subscribe({
          next: (d) => {
            this.draft.set(d.text);
            this.savedAt.set(d.updatedAt);
          },
          error: () => undefined,
        });
      }
    });
  }

  protected icon(kind: AssistantCitation['kind']): IconName {
    return KIND_ICON[kind];
  }

  protected kindLabel(kind: AssistantCitation['kind']): string {
    switch (kind) {
      case 'PAYMENT':
        return $localize`:@@assistant.kind.payment:Payment`;
      case 'EVIDENCE':
        return $localize`:@@assistant.kind.evidence:Evidence`;
      default:
        return $localize`:@@assistant.kind.policy:Policy`;
    }
  }

  /**
   * `corpus/screening-policy.md#4.2` → `screening-policy · 4.2`; this case's own sources by what
   * they are: `case/…#decision` → decision, `#evidence/0` → name check 1, `#rule/X` → X.
   */
  protected shortRef(ref: string): string {
    const [path, section = ''] = ref.split('#');
    if (path.startsWith('case/') || path.startsWith('payment/')) {
      if (path.startsWith('payment/')) {
        return $localize`:@@assistant.ref.payment:payment fields`;
      }
      if (section === 'decision') {
        return $localize`:@@assistant.ref.decision:decision`;
      }
      if (section.startsWith('evidence/')) {
        const n = Number(section.split('/')[1]) + 1;
        return $localize`:@@assistant.ref.nameCheck:name check ${n}:n:`;
      }
      return section.replace(/^rule\//, '');
    }
    const file = path.split('/').pop()?.replace(/\.md$/, '') ?? path;
    return section ? `${file} · ${section}` : file;
  }

  protected ask(preset?: string): void {
    if (preset) {
      this.question = preset;
    }
    this.asking.set(true);
    this.error.set(null);
    this.focused.set(null);
    this.api.explain(this.caseId(), this.question).subscribe({
      next: (a) => {
        this.asking.set(false);
        this.answer.set(a);
      },
      error: (e: unknown) => {
        this.asking.set(false);
        this.error.set(problemMessage(e));
      },
    });
  }

  protected draftReport(): void {
    this.drafting.set(true);
    this.draftError.set(null);
    this.api.draftReport(this.caseId()).subscribe({
      next: (a) => {
        this.drafting.set(false);
        this.draft.set(a.answer);
        this.draftModel.set(a.modelVersion);
        this.savedAt.set(null);
      },
      error: (e: unknown) => {
        this.drafting.set(false);
        this.draftError.set(problemMessage(e));
      },
    });
  }

  protected saveDraft(): void {
    const text = this.draft()?.trim();
    if (!text) {
      return;
    }
    this.saving.set(true);
    this.draftError.set(null);
    this.api.saveReportDraft(this.caseId(), text).subscribe({
      next: (d) => {
        this.saving.set(false);
        this.savedAt.set(d.updatedAt);
        this.notifier.show(
          'ok',
          $localize`:@@assistant.saved:Report draft saved. It stays in Rased.`,
        );
        this.changed.emit();
      },
      error: (e: unknown) => {
        this.saving.set(false);
        this.draftError.set(problemMessage(e));
      },
    });
  }
}
