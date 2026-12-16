import { computed, signal, Signal } from '@angular/core';
import { IconName } from './icon';

export type SortDir = 'asc' | 'desc';

/**
 * Click-to-sort for a table: click a column once for descending, again for ascending. Values are
 * compared as numbers when both are numbers (amounts arrive as strings), else as text.
 */
export class Sorter<T, K extends string> {
  readonly key = signal<K | null>(null);
  readonly dir = signal<SortDir>('desc');

  constructor(
    private readonly accessors: Record<K, (row: T) => string | number | null | undefined>,
    initial?: { key: K; dir: SortDir },
  ) {
    if (initial) {
      this.key.set(initial.key);
      this.dir.set(initial.dir);
    }
  }

  toggle(key: K): void {
    if (this.key() === key) {
      this.dir.update((d) => (d === 'desc' ? 'asc' : 'desc'));
    } else {
      this.key.set(key);
      this.dir.set('desc');
    }
  }

  ariaSort(key: K): 'ascending' | 'descending' | null {
    return this.key() === key ? (this.dir() === 'asc' ? 'ascending' : 'descending') : null;
  }

  icon(key: K): IconName {
    return this.key() !== key ? 'sort' : this.dir() === 'asc' ? 'chevronUp' : 'chevronDown';
  }

  sorted(rows: Signal<readonly T[]>): Signal<readonly T[]> {
    return computed(() => {
      const key = this.key();
      const list = rows();
      if (!key) {
        return list;
      }
      const get = this.accessors[key];
      const sign = this.dir() === 'asc' ? 1 : -1;
      return [...list].sort((a, b) => sign * compare(get(a), get(b)));
    });
  }
}

export function compare(a: unknown, b: unknown): number {
  if (a == null && b == null) {
    return 0;
  }
  if (a == null) {
    return -1;
  }
  if (b == null) {
    return 1;
  }
  const x = Number(a);
  const y = Number(b);
  if (!Number.isNaN(x) && !Number.isNaN(y) && a !== '' && b !== '') {
    return x - y;
  }
  return String(a).localeCompare(String(b));
}
