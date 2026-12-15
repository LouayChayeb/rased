import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  input,
  model,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { DatePipe } from '@angular/common';
import { Icon, IconName } from './icon';

/** The header every page starts with: title, one line of context, and the page's actions. */
@Component({
  selector: 'app-page-header',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<div class="text">
      <h1>{{ heading() }}</h1>
      @if (subtitle()) {
        <p class="sub">{{ subtitle() }}</p>
      }
    </div>
    <div class="actions"><ng-content /></div>`,
  styles: `
    :host {
      display: flex;
      align-items: flex-end;
      justify-content: space-between;
      gap: var(--s4);
      flex-wrap: wrap;
    }
    .sub {
      margin-top: 4px;
      font-size: 12.5px;
      color: var(--text-2);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--s2);
    }
  `,
})
export class PageHeader {
  readonly heading = input.required<string>();
  readonly subtitle = input<string>('');
}

/** Loading, empty, error and "not available yet" look the same everywhere. */
@Component({
  selector: 'app-state',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  host: { class: 'state', '[class.error]': "kind() === 'error'" },
  template: `@if (kind() === 'loading') {
      <span class="skeleton" style="width: 220px"></span>
      <span class="skeleton" style="width: 160px"></span>
      <span class="visually-hidden" role="status">{{ text() }}</span>
    } @else {
      <app-icon [name]="icon()" />
      <p [attr.role]="kind() === 'error' ? 'alert' : null">{{ text() }}</p>
      @if (hint()) {
        <p class="hint">{{ hint() }}</p>
      }
      <ng-content />
    }`,
})
export class StateView {
  readonly kind = input<'loading' | 'empty' | 'error' | 'unavailable'>('empty');
  readonly text = input.required<string>();
  readonly hint = input<string>('');
  readonly icon = input<IconName>('info');
}

/** Pages of a server-side list. */
@Component({
  selector: 'app-paginator',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  template: `<span class="dim num">{{ from() }}–{{ to() }} / {{ total() }}</span>
    <button
      type="button"
      class="btn btn-ghost btn-icon btn-sm"
      [disabled]="page() === 0"
      (click)="page.set(page() - 1)"
      i18n-aria-label="@@pager.prev"
      aria-label="Previous page"
    >
      <app-icon name="chevronLeft" />
    </button>
    <button
      type="button"
      class="btn btn-ghost btn-icon btn-sm"
      [disabled]="to() >= total()"
      (click)="page.set(page() + 1)"
      i18n-aria-label="@@pager.next"
      aria-label="Next page"
    >
      <app-icon name="chevronRight" />
    </button>`,
  styles: `
    :host {
      display: flex;
      align-items: center;
      justify-content: flex-end;
      gap: 4px;
      font-size: 12px;
    }
  `,
})
export class Paginator {
  readonly page = model(0);
  readonly size = input(50);
  readonly total = input(0);
  protected readonly from = computed(() =>
    this.total() === 0 ? 0 : this.page() * this.size() + 1,
  );
  protected readonly to = computed(() => Math.min(this.total(), (this.page() + 1) * this.size()));
}

/**
 * Two panes side by side; drag the bar between them (or use the arrow keys on it) to resize.
 * The width of the second pane is remembered per screen.
 */
@Component({
  selector: 'app-split',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[style.--side]': 'width() + "px"' },
  template: `<div class="first"><ng-content select="[first]" /></div>
    @if (showSecond()) {
      <div
        class="handle"
        role="separator"
        aria-orientation="vertical"
        tabindex="0"
        i18n-aria-label="@@split.resize"
        aria-label="Resize the panel"
        [attr.aria-valuenow]="width()"
        (pointerdown)="start($event)"
        (keydown)="key($event)"
      ></div>
      <div class="second"><ng-content select="[second]" /></div>
    }`,
  styles: `
    :host {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto var(--side);
      min-height: 0;
      height: 100%;
    }
    .first,
    .second {
      min-width: 0;
      min-height: 0;
      overflow: auto;
    }
    .handle {
      width: 5px;
      cursor: col-resize;
      background: var(--border);
      transition: background 0.1s;
    }
    .handle:hover,
    .handle:focus-visible {
      background: var(--accent);
      outline: none;
    }
    @media (max-width: 1000px) {
      :host {
        grid-template-columns: 1fr;
        grid-template-rows: auto auto;
        height: auto;
      }
      .handle {
        display: none;
      }
    }
  `,
})
export class SplitPane {
  readonly storageKey = input.required<string>();
  readonly initial = input(460);
  readonly showSecond = input(true);
  protected readonly width = signal(460);

  constructor() {
    effect(() => {
      const saved = Number(localStorage.getItem('rased.split.' + this.storageKey()));
      this.width.set(saved > 0 ? saved : this.initial());
    });
  }

  protected start(event: PointerEvent): void {
    const startX = event.clientX;
    const startW = this.width();
    const rtl = document.dir === 'rtl';
    const move = (e: PointerEvent) => this.set(startW + (rtl ? 1 : -1) * (e.clientX - startX));
    const up = () => {
      window.removeEventListener('pointermove', move);
      window.removeEventListener('pointerup', up);
    };
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', up);
  }

  protected key(event: KeyboardEvent): void {
    if (event.key === 'ArrowLeft') {
      this.set(this.width() + 24);
    } else if (event.key === 'ArrowRight') {
      this.set(this.width() - 24);
    }
  }

  private set(w: number): void {
    const clamped = Math.max(320, Math.min(window.innerWidth * 0.6, w));
    this.width.set(Math.round(clamped));
    try {
      localStorage.setItem('rased.split.' + this.storageKey(), String(this.width()));
    } catch {
      // private mode
    }
  }
}

/** A yes/no question before a consequential action. The action runs only on confirm. */
@Component({
  selector: 'app-confirm',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<dialog
    #dialog
    (close)="closed()"
    (cancel)="cancelled.emit()"
    aria-labelledby="confirm-title"
  >
    <h2 id="confirm-title">{{ heading() }}</h2>
    <div class="body"><ng-content /></div>
    <div class="buttons">
      <button type="button" class="btn" (click)="dialog.close('no')" i18n="@@confirm.cancel">
        Cancel
      </button>
      <button
        type="button"
        class="btn"
        [class.btn-danger]="tone() === 'danger'"
        [class.btn-success]="tone() === 'success'"
        [class.btn-primary]="tone() === 'primary'"
        (click)="dialog.close('yes')"
      >
        {{ confirmLabel() }}
      </button>
    </div>
  </dialog>`,
  styles: `
    dialog {
      width: min(440px, calc(100vw - 32px));
      padding: var(--s6);
      color: var(--text);
      background: var(--elevated);
      border: 1px solid var(--border);
      border-radius: var(--r-panel);
      box-shadow: 0 24px 64px rgb(0 0 0 / 0.6);
    }
    dialog::backdrop {
      background: rgb(0 0 0 / 0.6);
    }
    .body {
      margin: var(--s3) 0 var(--s6);
      color: var(--text-2);
    }
    .buttons {
      display: flex;
      justify-content: flex-end;
      gap: var(--s2);
    }
  `,
})
export class ConfirmDialog {
  readonly heading = input.required<string>();
  readonly confirmLabel = input.required<string>();
  readonly tone = input<'danger' | 'success' | 'primary'>('primary');
  readonly open = model(false);
  readonly confirmed = output<void>();
  readonly cancelled = output<void>();
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  constructor() {
    effect(() => {
      const d = this.dialog().nativeElement;
      if (this.open() && !d.open) {
        d.showModal?.();
      } else if (!this.open() && d.open) {
        d.close();
      }
    });
  }

  protected closed(): void {
    const d = this.dialog().nativeElement;
    this.open.set(false);
    if (d.returnValue === 'yes') {
      this.confirmed.emit();
    }
    d.returnValue = '';
  }
}

export interface TimelineItem {
  readonly at: string | null;
  readonly icon: IconName;
  readonly title: string;
  readonly detail?: string;
  readonly tone?: 'critical' | 'warning' | 'success' | 'info' | 'muted';
  /** Not happened yet: drawn hollow. */
  readonly pending?: boolean;
}

/** Events in time order, left to right (horizontal) or top to bottom. */
@Component({
  selector: 'app-timeline',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, Icon],
  host: { '[class.horizontal]': 'horizontal()' },
  templateUrl: './timeline.html',
  styleUrl: './timeline.scss',
})
export class Timeline {
  readonly items = input.required<readonly TimelineItem[]>();
  readonly horizontal = input(false);
}
