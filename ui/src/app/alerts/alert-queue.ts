import { DatePipe } from '@angular/common';
import { Component, computed, ElementRef, inject, signal, viewChild } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AgoPipe } from '../shared/ago';
import { ReasonChip, RiskRing, StatusChip } from '../shared/bits';
import { Icon } from '../shared/icon';
import { HIGH_RISK, RiskLevel, riskLevel } from '../shared/labels';
import { Changes } from '../shared/pulse';
import { CaseActionKind, CasesApi, CaseSummary } from './cases-api';
import { problemMessage } from './problem-message';

/**
 * The alert queue (US-13, US-14): held payments that still need review, highest risk first, as
 * the server sorts them. Select a row, write why, then clear or escalate: three clicks
 * (AC-US-13.3). Keyboard: j / k or the arrows move, c / e choose clear or escalate and jump to
 * the comment, Ctrl+Enter sends. The keys are shown as key caps on the screen, not explained.
 * A violet two-person icon marks the actions that will wait for a second person (four-eyes).
 */
@Component({
  selector: 'app-alert-queue',
  imports: [DatePipe, FormsModule, RouterLink, AgoPipe, Icon, ReasonChip, RiskRing, StatusChip],
  templateUrl: './alert-queue.html',
  styleUrl: './alert-queue.scss',
  host: { '(document:keydown)': 'onKey($event)' },
})
export class AlertQueue {
  private readonly api = inject(CasesApi);
  private readonly router = inject(Router);
  private readonly changes = inject(Changes);
  private readonly commentBox = viewChild<ElementRef<HTMLTextAreaElement>>('commentBox');

  protected readonly page = rxResource({ stream: () => this.api.queue(0, 50) });
  protected readonly items = computed<readonly CaseSummary[]>(() =>
    this.page.hasValue() ? this.page.value().items : [],
  );
  protected readonly selected = signal(0);
  protected readonly current = computed(
    () => this.items()[Math.min(this.selected(), this.items().length - 1)],
  );
  protected readonly action = signal<CaseActionKind>('CLEAR');
  protected readonly comment = signal('');
  protected readonly sending = signal(false);
  protected readonly message = signal<{
    kind: 'ok' | 'error';
    text: string;
    pending?: boolean;
  } | null>(null);

  protected readonly secondPerson = $localize`:@@alerts.secondPerson:Needs a second person`;

  private readonly levelLabels: Record<RiskLevel, string> = {
    high: $localize`:@@risk.high:High`,
    medium: $localize`:@@risk.medium:Medium`,
    low: $localize`:@@risk.low:Low`,
  };

  /** How many alerts of each risk level are on the screen, for the bar at the top. */
  protected readonly mix = computed(() =>
    (['high', 'medium', 'low'] as const)
      .map((level) => ({
        level,
        label: this.levelLabels[level],
        count: this.items().filter((i) => riskLevel(i.riskScore) === level).length,
      }))
      .filter((s) => s.count > 0),
  );

  /** Same rule as the server: escalating always, clearing only at high risk. */
  protected needsSecond(item: CaseSummary, action: CaseActionKind): boolean {
    return action === 'ESCALATE' || Number(item.riskScore) >= HIGH_RISK;
  }

  protected openCase(caseId: string): void {
    void this.router.navigate(['/cases', caseId]);
  }

  protected select(index: number): void {
    this.selected.set(index);
  }

  protected choose(action: CaseActionKind): void {
    this.action.set(action);
    this.commentBox()?.nativeElement.focus();
  }

  protected send(action: CaseActionKind): void {
    const item = this.current();
    const comment = this.comment().trim();
    if (!item || this.sending()) {
      return;
    }
    this.action.set(action);
    if (comment.length === 0) {
      this.message.set({
        kind: 'error',
        text: $localize`:@@alerts.commentRequired:Write why before you clear or escalate.`,
      });
      this.commentBox()?.nativeElement.focus();
      return;
    }
    this.sending.set(true);
    this.api.act(item.caseId, action, comment).subscribe({
      next: (result) => {
        this.sending.set(false);
        this.comment.set('');
        const pending = result.status === 'PENDING_APPROVAL';
        this.message.set({
          kind: 'ok',
          pending,
          text: pending
            ? $localize`:@@alerts.pending:Sent for approval: a supervisor must confirm this decision.`
            : $localize`:@@alerts.cleared:Cleared. The payment can go ahead.`,
        });
        this.page.reload();
        this.changes.bump();
      },
      error: (e: unknown) => {
        this.sending.set(false);
        this.message.set({ kind: 'error', text: problemMessage(e) });
      },
    });
  }

  protected onKey(event: KeyboardEvent): void {
    const target = event.target as HTMLElement | null;
    const typing = !!target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName);
    if (typing) {
      if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
        this.send(this.action());
        event.preventDefault();
      }
      return; // other keys are just typing
    }
    const last = this.items().length - 1;
    if (last < 0) {
      return;
    }
    if (event.key === 'j' || event.key === 'ArrowDown') {
      this.selected.update((i) => Math.min(i + 1, last));
      event.preventDefault();
    } else if (event.key === 'k' || event.key === 'ArrowUp') {
      this.selected.update((i) => Math.max(i - 1, 0));
      event.preventDefault();
    } else if (event.key === 'c') {
      this.choose('CLEAR');
      event.preventDefault();
    } else if (event.key === 'e') {
      this.choose('ESCALATE');
      event.preventDefault();
    }
  }
}
