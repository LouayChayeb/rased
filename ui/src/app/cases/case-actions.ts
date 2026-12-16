import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CaseActionKind, CasesApi } from '../alerts/cases-api';
import { problemMessage } from '../alerts/problem-message';
import { Icon } from '../shared/icon';
import { HIGH_RISK, statusLook } from '../shared/labels';
import { Changes } from '../shared/pulse';
import { Notifier } from '../shared/toasts';
import { ConfirmDialog } from '../shared/ui';

/**
 * Clear or escalate one case, with a reason, after a confirmation. Says before the click whether
 * a supervisor must approve, and reports only what the server answered (never success before
 * it). Only for statuses an analyst can still act on.
 */
@Component({
  selector: 'app-case-actions',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, Icon, ConfirmDialog],
  template: `
    @if (actionable()) {
      <div class="field">
        <label [for]="'why-' + caseId()" i18n="@@alerts.commentLabel">Why (required)</label>
        <textarea
          [id]="'why-' + caseId()"
          rows="3"
          maxlength="2000"
          [(ngModel)]="comment"
        ></textarea>
      </div>
      <div class="buttons">
        <button type="button" class="btn btn-success" [disabled]="sending()" (click)="ask('CLEAR')">
          <app-icon name="check" /><ng-container i18n="@@alerts.clear">Clear</ng-container>
        </button>
        <button
          type="button"
          class="btn btn-danger"
          [disabled]="sending()"
          (click)="ask('ESCALATE')"
        >
          <app-icon name="arrowUp" /><ng-container i18n="@@alerts.escalate">Escalate</ng-container>
        </button>
      </div>
      <p class="four">
        <app-icon name="users" />
        @if (highRisk()) {
          <ng-container i18n="@@alerts.bothNeedSecond"
            >Clear and Escalate both go to a supervisor for approval.</ng-container
          >
        } @else {
          <ng-container i18n="@@alerts.escalateNeedsSecond"
            >Escalate goes to a supervisor for approval. Clear takes effect at once.</ng-container
          >
        }
      </p>
      @if (error(); as e) {
        <p class="notice error" role="alert"><app-icon name="x" />{{ e }}</p>
      }
      <app-confirm
        [(open)]="confirming"
        [heading]="pending() === 'CLEAR' ? clearTitle : escalateTitle"
        [confirmLabel]="pending() === 'CLEAR' ? clearLabel : escalateLabel"
        [tone]="pending() === 'CLEAR' ? 'success' : 'danger'"
        (confirmed)="send()"
      >
        <p>{{ comment }}</p>
        @if (pending() === 'ESCALATE' || highRisk()) {
          <p class="four">
            <app-icon name="users" /><ng-container i18n="@@actions.waits"
              >This waits for a supervisor.</ng-container
            >
          </p>
        }
      </app-confirm>
    } @else {
      <p class="notice info"><app-icon name="lock" />{{ closedText() }}</p>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 10px;
    }
    .buttons {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 8px;
    }
    .four {
      display: flex;
      gap: 8px;
      font-size: 12px;
      color: var(--warning);
      margin-top: 8px;
    }
    app-confirm p:first-child {
      color: var(--text);
      font-style: italic;
    }
  `,
})
export class CaseActions {
  private readonly api = inject(CasesApi);
  private readonly changes = inject(Changes);
  private readonly notifier = inject(Notifier);

  readonly caseId = input.required<string>();
  readonly status = input.required<string>();
  readonly riskScore = input.required<string>();
  readonly done = output<string>();

  protected comment = '';
  protected readonly pending = signal<CaseActionKind>('CLEAR');
  protected readonly confirming = signal(false);
  protected readonly sending = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly actionable = computed(() => ['OPEN', 'IN_REVIEW'].includes(this.status()));
  protected readonly highRisk = computed(() => Number(this.riskScore()) >= HIGH_RISK);
  protected readonly closedText = computed(() =>
    this.status() === 'PENDING_APPROVAL'
      ? $localize`:@@actions.waiting:A decision is waiting for a supervisor.`
      : $localize`:@@actions.closed:Decided: ${statusLook(this.status()).label}:status:.`,
  );

  protected readonly clearTitle = $localize`:@@actions.clearTitle:Clear this case?`;
  protected readonly escalateTitle = $localize`:@@actions.escalateTitle:Escalate this case?`;
  protected readonly clearLabel = $localize`:@@alerts.clear:Clear`;
  protected readonly escalateLabel = $localize`:@@alerts.escalate:Escalate`;

  protected ask(kind: CaseActionKind): void {
    if (!this.comment.trim()) {
      this.error.set($localize`:@@alerts.commentRequired:Write why before you clear or escalate.`);
      return;
    }
    this.error.set(null);
    this.pending.set(kind);
    this.confirming.set(true);
  }

  protected send(): void {
    this.sending.set(true);
    this.api.act(this.caseId(), this.pending(), this.comment.trim()).subscribe({
      next: (r) => {
        this.sending.set(false);
        this.comment = '';
        this.notifier.show(
          'ok',
          r.status === 'PENDING_APPROVAL'
            ? $localize`:@@alerts.pending:Sent for approval: a supervisor must confirm this decision.`
            : $localize`:@@alerts.cleared:Cleared. The payment can go ahead.`,
        );
        this.changes.bump();
        this.done.emit(r.status);
      },
      error: (e: unknown) => {
        this.sending.set(false);
        this.error.set(problemMessage(e));
      },
    });
  }
}
