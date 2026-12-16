import { Injectable, signal } from '@angular/core';

const COLLAPSED_KEY = 'rased.sidebar.collapsed';

/** Per-browser display choices, remembered in localStorage. */
@Injectable({ providedIn: 'root' })
export class ShellPrefs {
  readonly collapsed = signal(read(COLLAPSED_KEY) === 'true');

  setCollapsed(value: boolean): void {
    this.collapsed.set(value);
    try {
      localStorage.setItem(COLLAPSED_KEY, String(value));
    } catch {
      // private mode: remembered for this page only
    }
  }
}

function read(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}
