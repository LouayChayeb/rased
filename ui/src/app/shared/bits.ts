import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Icon } from './icon';
import { reasonLook, RISK_TONE, riskLevel, statusLook } from './labels';

/**
 * Risk as a ring that fills up, coloured by level: the number in the middle is the score the
 * server computed (0 to 1). `.risk` carries the raw score and `data-level` the level.
 */
@Component({
  selector: 'app-risk',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'r-risk',
    '[attr.data-level]': 'level()',
    '[style.--size]': 'size() + "px"',
  },
  template: `<svg viewBox="0 0 36 36" aria-hidden="true" focusable="false">
      <circle class="track" cx="18" cy="18" r="15.5" />
      <circle
        class="fill"
        cx="18"
        cy="18"
        r="15.5"
        pathLength="100"
        [attr.stroke-dasharray]="percent() + ' 100'"
      />
    </svg>
    <span class="risk num" [attr.data-level]="level()">{{ shown() }}</span>`,
  styles: `
    :host {
      --size: 44px;
      position: relative;
      display: inline-grid;
      place-items: center;
      width: var(--size);
      height: var(--size);
      flex: none;
      color: var(--ok);
    }
    :host([data-level='medium']) {
      color: var(--warn);
    }
    :host([data-level='high']) {
      color: var(--danger);
    }
    svg {
      position: absolute;
      inset: 0;
      transform: rotate(-90deg);
    }
    circle {
      fill: none;
      stroke-width: 3.2;
    }
    .track {
      stroke: var(--border);
    }
    .fill {
      stroke: currentColor;
      stroke-linecap: round;
      filter: drop-shadow(0 0 3px currentColor);
      transition: stroke-dasharray 0.6s var(--ease);
    }
    .risk {
      position: relative;
      font-family: var(--font);
      font-size: calc(var(--size) * 0.26);
      font-weight: 700;
      letter-spacing: -0.02em;
      color: var(--text);
    }
  `,
})
export class RiskRing {
  readonly score = input.required<string>();
  readonly size = input(44);
  protected readonly level = computed(() => riskLevel(this.score()));
  protected readonly percent = computed(() =>
    Math.max(0, Math.min(100, Number(this.score()) * 100)).toFixed(1),
  );
  /** Two decimals are enough to read; the full value is in the case. */
  protected readonly shown = computed(() => Number(this.score()).toFixed(2));
  protected readonly tone = computed(() => RISK_TONE[this.level()]);
}

/** A case status as a coloured chip; `data-status` keeps the server's code. */
@Component({
  selector: 'app-status',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  host: { class: 'chip', '[attr.data-tone]': 'look().tone', '[attr.data-status]': 'status()' },
  template: `<app-icon [name]="look().icon" />{{ look().label }}`,
})
export class StatusChip {
  readonly status = input.required<string>();
  protected readonly look = computed(() => statusLook(this.status()));
}

/** Why a payment was held, as an icon chip; hover for the longer wording. */
@Component({
  selector: 'app-reason',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  host: {
    class: 'chip',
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
  host: { class: 'r-meter', '[attr.data-tone]': 'tone()' },
  template: `<span class="bar" [style.width.%]="percent()"></span>`,
  styles: `
    :host {
      display: block;
      height: 6px;
      border-radius: 99px;
      background: var(--border);
      overflow: hidden;
      color: var(--accent);
    }
    :host([data-tone='danger']) {
      color: var(--danger);
    }
    :host([data-tone='warn']) {
      color: var(--warn);
    }
    :host([data-tone='ok']) {
      color: var(--ok);
    }
    .bar {
      display: block;
      height: 100%;
      border-radius: inherit;
      background: linear-gradient(
        90deg,
        color-mix(in srgb, currentColor 55%, transparent),
        currentColor
      );
      box-shadow: 0 0 8px currentColor;
    }
  `,
})
export class Meter {
  readonly value = input.required<string | number>();
  readonly tone = input<string>('accent');
  protected readonly percent = computed(() =>
    Math.max(0, Math.min(100, Number(this.value()) * 100)),
  );
}
