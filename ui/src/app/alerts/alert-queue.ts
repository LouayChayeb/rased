import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { CasesApi, CaseSummary } from './cases-api';

/**
 * The alert queue (US-13): held payments that still need review, highest risk first, as the
 * server sorts them. Keyboard: j / k or the arrow keys move the selection (FR-CAS-02).
 */
@Component({
  selector: 'app-alert-queue',
  imports: [DatePipe],
  templateUrl: './alert-queue.html',
  styleUrl: './alert-queue.scss',
  host: { '(document:keydown)': 'onKey($event)' },
})
export class AlertQueue {
  private readonly api = inject(CasesApi);

  protected readonly page = rxResource({ stream: () => this.api.queue(0, 50) });
  protected readonly items = computed<readonly CaseSummary[]>(() =>
    this.page.hasValue() ? this.page.value().items : [],
  );
  protected readonly selected = signal(0);

  protected riskLevel(score: string): 'high' | 'medium' | 'low' {
    const s = Number(score);
    return s >= 0.9 ? 'high' : s >= 0.75 ? 'medium' : 'low';
  }

  protected select(index: number): void {
    this.selected.set(index);
  }

  protected onKey(event: KeyboardEvent): void {
    const target = event.target as HTMLElement | null;
    if (target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName)) {
      return; // typing in a field, not a shortcut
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
    }
  }
}
