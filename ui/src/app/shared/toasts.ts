import { ChangeDetectionStrategy, Component, inject, Injectable, signal } from '@angular/core';
import { Icon } from './icon';

export interface Toast {
  readonly id: number;
  readonly kind: 'ok' | 'error' | 'warn';
  readonly text: string;
}

/**
 * Short notices in the corner, after the server has answered (never before). Screens that also
 * show the result in place keep their own role="status" text; toasts are an extra.
 */
@Injectable({ providedIn: 'root' })
export class Notifier {
  readonly toasts = signal<readonly Toast[]>([]);
  private next = 1;

  show(kind: Toast['kind'], text: string): void {
    const id = this.next++;
    this.toasts.update((t) => [...t, { id, kind, text }]);
    setTimeout(() => this.dismiss(id), kind === 'error' ? 8000 : 4500);
  }

  dismiss(id: number): void {
    this.toasts.update((t) => t.filter((x) => x.id !== id));
  }
}

@Component({
  selector: 'app-toasts',
  host: { 'aria-live': 'polite' },
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  template: `@for (t of notifier.toasts(); track t.id) {
    <div class="toast notice" [class]="t.kind">
      <app-icon [name]="t.kind === 'ok' ? 'check' : t.kind === 'error' ? 'x' : 'alert'" />
      <span>{{ t.text }}</span>
      <button
        type="button"
        class="btn btn-ghost btn-icon btn-sm"
        (click)="notifier.dismiss(t.id)"
        i18n-aria-label="@@toast.close"
        aria-label="Close"
      >
        <app-icon name="x" />
      </button>
    </div>
  }`,
  styles: `
    :host {
      position: fixed;
      bottom: 16px;
      inset-inline-end: 16px;
      z-index: 50;
      display: grid;
      gap: 8px;
      width: min(380px, calc(100vw - 32px));
    }
    .toast {
      background: var(--elevated);
      box-shadow: 0 8px 24px rgb(0 0 0 / 0.5);
    }
    .toast span {
      flex: 1;
    }
  `,
})
export class Toasts {
  protected readonly notifier = inject(Notifier);
}
