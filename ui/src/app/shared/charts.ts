import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';

export interface ColumnSeries {
  readonly name: string;
  /** A chart colour (validated pair: --chart-1, --chart-2), never a status colour. */
  readonly color: string;
}

export interface Column {
  readonly label: string;
  /** Short label under the axis; empty to skip this tick. */
  readonly tick: string;
  /** One value per series, stacked from the baseline in series order. */
  readonly values: readonly number[];
}

/**
 * Columns, stacked when there are several series: thin bars from one baseline, a 2px surface gap
 * between segments, recessive grid, a hover tooltip and the same numbers as a hidden table for
 * screen readers. Optional dashed reference line at an x position (e.g. the 0.85 four-eyes
 * threshold of a risk histogram).
 */
@Component({
  selector: 'app-columns',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="plot" (mouseleave)="hover.set(null)">
      <svg
        [attr.viewBox]="'0 0 ' + W + ' ' + H"
        preserveAspectRatio="none"
        aria-hidden="true"
        focusable="false"
      >
        @for (g of grid(); track g.y) {
          <line class="grid" x1="0" [attr.x2]="W" [attr.y1]="g.y" [attr.y2]="g.y" />
        }
        @for (c of bars(); track $index) {
          @for (s of c.segments; track $index) {
            @if (s.h > 0) {
              <rect
                [attr.x]="c.x"
                [attr.y]="s.y"
                [attr.width]="c.w"
                [attr.height]="s.h"
                [attr.fill]="s.color"
                [attr.rx]="s.top ? 2 : 0"
              />
            }
          }
          <rect
            class="hit"
            [attr.x]="c.slotX"
            y="0"
            [attr.width]="c.slotW"
            [attr.height]="H"
            (mouseenter)="hover.set($index)"
          />
        }
        @if (refX() !== null) {
          <line class="ref" [attr.x1]="refX()" [attr.x2]="refX()" y1="0" [attr.y2]="H" />
        }
      </svg>
      <div class="y-max num">{{ max() }}</div>
      @if (refX() !== null) {
        <div
          class="ref-label"
          [class.before]="refX()! > W * 0.6"
          [style.left.%]="(refX()! / W) * 100"
        >
          {{ refLabel() }}
        </div>
      }
      @if (hover() !== null && columns()[hover()!]; as c) {
        <div
          class="tip"
          [style.left.%]="((hover()! + 0.5) / columns().length) * 100"
          [class.flip]="hover()! > columns().length / 2"
        >
          <strong>{{ c.label }}</strong>
          @for (s of series(); track s.name; let i = $index) {
            <span class="row"
              ><i [style.background]="s.color"></i>{{ s.name }}
              <b class="num">{{ c.values[i] }}</b></span
            >
          }
        </div>
      }
    </div>
    <div class="ticks">
      @for (c of columns(); track $index) {
        <span>{{ c.tick }}</span>
      }
    </div>
    @if (series().length > 1) {
      <div class="legend">
        @for (s of series(); track s.name) {
          <span><i [style.background]="s.color"></i>{{ s.name }}</span>
        }
      </div>
    }
    <table class="visually-hidden">
      <caption>
        {{
          caption()
        }}
      </caption>
      <tr>
        <th></th>
        @for (s of series(); track s.name) {
          <th>{{ s.name }}</th>
        }
      </tr>
      @for (c of columns(); track $index) {
        <tr>
          <th>{{ c.label }}</th>
          @for (v of c.values; track $index) {
            <td>{{ v }}</td>
          }
        </tr>
      }
    </table>
  `,
  styles: `
    :host {
      display: grid;
      gap: 6px;
    }
    .plot {
      position: relative;
      height: var(--chart-h, 160px);
    }
    svg {
      display: block;
      width: 100%;
      height: 100%;
      overflow: visible;
    }
    .grid {
      stroke: var(--border);
      stroke-width: 1;
      vector-effect: non-scaling-stroke;
    }
    .ref {
      stroke: var(--text-2);
      stroke-width: 1.5;
      stroke-dasharray: 6 4;
      vector-effect: non-scaling-stroke;
    }
    .hit {
      fill: transparent;
    }
    .hit:hover {
      fill: rgb(255 255 255 / 0.03);
    }
    .y-max {
      position: absolute;
      top: -2px;
      inset-inline-start: 0;
      font-size: 10.5px;
      color: var(--text-3);
      background: var(--panel);
      padding-inline-end: 4px;
    }
    .ref-label {
      position: absolute;
      top: -2px;
      transform: translateX(4px);
      font-size: 10.5px;
      color: var(--text-2);
      white-space: nowrap;
    }
    .ref-label.before {
      transform: translateX(calc(-100% - 4px));
    }
    .ticks {
      display: flex;
      font-size: 10.5px;
      color: var(--text-3);
    }
    .ticks span {
      flex: 1;
      min-width: 0;
      overflow: visible;
      white-space: nowrap;
    }
    .legend {
      display: flex;
      gap: 14px;
      font-size: 11.5px;
      color: var(--text-2);
    }
    .legend i,
    .tip i {
      display: inline-block;
      width: 8px;
      height: 8px;
      margin-inline-end: 6px;
      border-radius: 2px;
    }
    .tip {
      position: absolute;
      top: 8px;
      z-index: 2;
      display: grid;
      gap: 3px;
      min-width: 130px;
      padding: 8px 10px;
      font-size: 11.5px;
      background: var(--elevated);
      border: 1px solid var(--border-2);
      border-radius: 6px;
      transform: translateX(10px);
      pointer-events: none;
    }
    .tip.flip {
      transform: translateX(calc(-100% - 10px));
    }
    .tip .row {
      display: flex;
      align-items: center;
      color: var(--text-2);
    }
    .tip b {
      margin-inline-start: auto;
      padding-inline-start: 12px;
      color: var(--text);
    }
  `,
})
export class Columns {
  readonly columns = input.required<readonly Column[]>();
  readonly series = input.required<readonly ColumnSeries[]>();
  readonly caption = input('');
  /** Reference line before this column index (fractional allowed), with its label. */
  readonly refAt = input<number | null>(null);
  readonly refLabel = input('');

  protected readonly W = 600;
  protected readonly H = 160;
  protected readonly hover = signal<number | null>(null);

  protected readonly max = computed(() => {
    const m = Math.max(0, ...this.columns().map((c) => c.values.reduce((a, b) => a + b, 0)));
    return m === 0 ? 1 : niceCeil(m);
  });

  protected readonly grid = computed(() => [0, 0.5, 1].map((f) => ({ y: this.H * f })));

  protected readonly refX = computed(() => {
    const at = this.refAt();
    return at === null ? null : (at / Math.max(1, this.columns().length)) * this.W;
  });

  protected readonly bars = computed(() => {
    const cols = this.columns();
    const slotW = this.W / Math.max(1, cols.length);
    const w = Math.max(1, Math.min(24, slotW * 0.62));
    const series = this.series();
    return cols.map((c, i) => {
      let base = this.H;
      const last = c.values.reduce((acc, v, j) => (v > 0 ? j : acc), -1);
      const segments = c.values.map((v, j) => {
        const h = (v / this.max()) * this.H;
        const gap = j > 0 && h > 2 ? 2 : 0;
        base -= h;
        return {
          y: base + gap,
          h: Math.max(0, h - gap),
          color: series[j]?.color ?? 'currentColor',
          top: j === last,
        };
      });
      return { x: i * slotW + (slotW - w) / 2, w, slotX: i * slotW, slotW, segments };
    });
  });
}

/** 1, 2, 5 × 10ⁿ at or above the value, so the top gridline reads as a round number. */
export function niceCeil(v: number): number {
  const p = Math.pow(10, Math.floor(Math.log10(v)));
  for (const m of [1, 2, 5, 10]) {
    if (m * p >= v) {
      return m * p;
    }
  }
  return 10 * p;
}
