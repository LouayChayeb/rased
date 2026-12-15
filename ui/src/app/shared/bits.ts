import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Icon } from './icon';
import { reasonLook, RISK_LOOK, riskLevel, statusLook } from './labels';

/**
 * Risk as the server's score, a short bar, and the band in words, so it never depends on colour
 * alone. `.risk` holds the score (two decimals) and `data-level` the band.
 */
@Component({
  selector: 'app-risk',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'r-risk', '[attr.data-level]': 'level()', '[class.compact]': 'compact()' },
  template: `<span class="risk num" [attr.data-level]="level()">{{ shown() }}</span>
    <span class="bar" aria-hidden="true"><span [style.width.%]="percent()"></span></span>
    @if (!compact()) {
      <span class="level">{{ look().label }}</span>
    } @else {
      <span class="visually-hidden">{{ look().label }}</span>
    }`,
  styles: `
    :host {
      --c: var(--text-2);
      display: inline-flex;
      align-items: center;
      gap: 8px;
      font-size: 12.5px;
    }
    :host([data-level='critical']),
    :host([data-level='high']) {
      --c: var(--critical);
      --fg: var(--critical-fg);
    }
    :host([data-level='medium']) {
      --c: var(--warning);
      --fg: var(--warning-fg);
    }
    .risk {
      min-width: 2.2em;
      font-weight: 600;
      color: var(--text);
    }
    .bar {
      width: 44px;
      height: 4px;
      background: var(--hover);
      border-radius: 2px;
      overflow: hidden;
    }
    .bar span {
      display: block;
      height: 100%;
      background: var(--c);
    }
    .level {
      font-size: 11.5px;
      font-weight: 600;
      color: var(--fg, var(--c));
    }
    :host([data-level='low']) .level {
      color: var(--text-2);
    }
  `,
})
export class RiskIndicator {
  readonly score = input.required<string>();
  readonly compact = input(false);
  protected readonly level = computed(() => riskLevel(this.score()));
  protected readonly look = computed(() => RISK_LOOK[this.level()]);
  protected readonly percent = computed(() =>
    Math.max(0, Math.min(100, Number(this.score()) * 100)),
  );
  /** Two decimals are enough to read; the case shows the evidence behind it. */
  protected readonly shown = computed(() => Number(this.score()).toFixed(2));
}

/** A case status as a badge with icon and words; `data-status` keeps the server's code. */
@Component({
  selector: 'app-status',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  host: { class: 'badge', '[attr.data-tone]': 'look().tone', '[attr.data-status]': 'status()' },
  template: `<app-icon [name]="look().icon" />{{ look().label }}`,
})
export class StatusChip {
  readonly status = input.required<string>();
  protected readonly look = computed(() => statusLook(this.status()));
}

/** Why a payment was held, as a badge; hover for the longer wording. */
@Component({
  selector: 'app-reason',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  host: {
    class: 'badge',
    '[attr.data-tone]': 'look().tone',
    '[attr.data-reason]': 'reason()',
    '[attr.title]': 'look().hint ?? null',
  },
  template: `<app-icon [name]="look().icon" />{{ look().label }}`,
})
export class ReasonChip {
  readonly reason = input.required<string>();
  protected readonly look = computed(() => reasonLook(this.reason()));
}

/** A thin bar from 0 to 1, for matcher scores and the like. */
@Component({
  selector: 'app-meter',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.data-tone]': 'tone()' },
  template: `<span class="bar" [style.width.%]="percent()"></span>`,
  styles: `
    :host {
      display: block;
      height: 4px;
      border-radius: 2px;
      background: var(--hover);
      overflow: hidden;
      color: var(--accent);
    }
    :host([data-tone='critical']) {
      color: var(--critical);
    }
    :host([data-tone='warning']) {
      color: var(--warning);
    }
    :host([data-tone='success']) {
      color: var(--success);
    }
    :host([data-tone='teal']) {
      color: var(--teal);
    }
    .bar {
      display: block;
      height: 100%;
      background: currentColor;
    }
  `,
})
export class Meter {
  readonly value = input.required<string | number>();
  readonly tone = input<string>('info');
  protected readonly percent = computed(() =>
    Math.max(0, Math.min(100, Number(this.value()) * 100)),
  );
}
