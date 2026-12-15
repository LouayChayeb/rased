import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Icon } from './icon';
import { FOUR_EYES_AT, percent, reasonLook, riskLevel, statusLook } from './labels';

/** Why a payment was held, as a coloured chip with an icon. The raw code is the tooltip. */
@Component({
  selector: 'app-reason',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span class="chip" [attr.data-tone]="look().tone" [title]="code()"
    ><app-icon [name]="look().icon" [size]="14" />{{ look().label }}</span
  >`,
})
export class ReasonChip {
  readonly code = input.required<string>();
  protected readonly look = computed(() => reasonLook(this.code()));
}

/** A case status as a pill. `data-status` keeps the API code for tests and styling. */
@Component({
  selector: 'app-status',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span
    class="chip pill"
    [attr.data-tone]="look().tone"
    [attr.data-status]="code()"
    [title]="code()"
    ><app-icon [name]="look().icon" [size]="14" />{{ look().label }}</span
  >`,
})
export class StatusPill {
  readonly code = input.required<string>();
  protected readonly look = computed(() => statusLook(this.code()));
}

/**
 * A score from 0 to 1 as a bar. With `fourEyes`, a notch marks the level from which clearing
 * needs a second person. Decorative: the number is always written next to it.
 */
@Component({
  selector: 'app-meter',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'aria-hidden': 'true', class: 'meter', '[attr.data-level]': 'level()' },
  template: `<span class="meter-fill" [style.width]="width()"></span>
    @if (fourEyes()) {
      <span class="meter-mark" [style.inset-inline-start]="mark"></span>
    }`,
})
export class Meter {
  readonly score = input.required<string | number>();
  readonly fourEyes = input(false);
  readonly tone = input<'risk' | 'plain'>('risk');

  protected readonly mark = percent(FOUR_EYES_AT);
  protected readonly width = computed(() => percent(this.score()));
  protected readonly level = computed(() =>
    this.tone() === 'plain' ? 'plain' : riskLevel(this.score()),
  );
}
