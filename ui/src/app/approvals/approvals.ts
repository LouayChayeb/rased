import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { CurrentUser } from '../auth/current-user';
import { CasesApi, PendingApproval } from '../alerts/cases-api';
import { problemMessage } from '../alerts/problem-message';
import { Meter, ReasonChip } from '../ui/chips';
import { Icon } from '../ui/icon';
import { riskLevel, statusLook } from '../ui/labels';

/**
 * Four-eyes approvals for supervisors (US-15). A supervisor's own proposals are shown but can't
 * be decided here; the server refuses it anyway (the real guard is in the domain).
 */
@Component({
  selector: 'app-approvals',
  imports: [DatePipe, FormsModule, RouterLink, Icon, Meter, ReasonChip],
  templateUrl: './approvals.html',
  styleUrl: './approvals.scss',
})
export class Approvals {
  private readonly api = inject(CasesApi);
  protected readonly currentUser = inject(CurrentUser);

  protected readonly pending = rxResource({ stream: () => this.api.pendingApprovals() });
  protected readonly comments = signal<Record<string, string>>({});
  protected readonly message = signal<{ kind: 'ok' | 'error'; text: string } | null>(null);

  protected readonly level = riskLevel;

  protected isOwn(a: PendingApproval): boolean {
    return a.maker === this.currentUser.user()?.name;
  }

  protected setComment(id: string, text: string): void {
    this.comments.update((c) => ({ ...c, [id]: text }));
  }

  protected decide(a: PendingApproval, result: 'APPROVE' | 'REJECT'): void {
    const comment = (this.comments()[a.approvalId] ?? '').trim();
    if (comment.length === 0) {
      this.message.set({
        kind: 'error',
        text: $localize`:@@approvals.commentRequired:Write why before you approve or reject.`,
      });
      return;
    }
    this.api.decide(a.approvalId, result, comment).subscribe({
      next: (r) => {
        this.message.set({
          kind: 'ok',
          text: $localize`:@@approvals.doneLabel:Done. The case is now: ${statusLook(r.status).label}:status:`,
        });
        this.pending.reload();
      },
      error: (e: unknown) => this.message.set({ kind: 'error', text: problemMessage(e) }),
    });
  }
}
