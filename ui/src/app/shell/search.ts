import { HttpClient, HttpParams } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { Router } from '@angular/router';
import { QueuePage } from '../alerts/cases-api';
import { CurrentUser } from '../auth/current-user';
import { Icon, IconName } from '../shared/icon';
import { reasonLook, statusLook } from '../shared/labels';
import { navFor } from './nav';

interface Hit {
  readonly kind: string;
  readonly icon: IconName;
  readonly title: string;
  readonly detail: string;
  readonly link: string;
}

const MAX_HITS = 8;

/**
 * Global search (Ctrl+K or /): screens by name, and open cases by case number, reason or status.
 * Cases come from the same cases API the queue uses, read once when the box opens, so search
 * shows only what the user may see. Payments and entities join when their read endpoints exist.
 */
@Component({
  selector: 'app-search',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [Icon],
  host: { '(document:keydown)': 'onGlobalKey($event)' },
  templateUrl: './search.html',
  styleUrl: './search.scss',
})
export class GlobalSearch {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly currentUser = inject(CurrentUser);
  private readonly box = viewChild.required<ElementRef<HTMLInputElement>>('box');

  protected readonly query = signal('');
  protected readonly open = signal(false);
  protected readonly active = signal(0);
  private readonly cases = signal<QueuePage['items']>([]);
  private loaded = false;

  protected readonly pageKind = $localize`:@@search.kind.page:Screen`;
  protected readonly caseKind = $localize`:@@search.kind.case:Case`;

  protected readonly hits = computed<Hit[]>(() => {
    const q = this.query().trim().toLowerCase();
    if (!q) {
      return [];
    }
    const pages = navFor(this.currentUser.user()?.roles ?? [])
      .filter((n) => n.label.toLowerCase().includes(q))
      .map((n) => ({
        kind: this.pageKind,
        icon: n.icon,
        title: n.label,
        detail: '',
        link: n.path,
      }));
    const cases = this.cases()
      .filter((c) => {
        const words = [
          c.caseId,
          c.paymentId,
          statusLook(c.status).label,
          ...c.holdReasons.map((r) => reasonLook(r).label),
        ];
        return words.some((w) => w.toLowerCase().includes(q));
      })
      .map((c) => ({
        kind: this.caseKind,
        icon: 'folder' as IconName,
        title: '#' + c.caseId.slice(0, 8),
        detail: `${c.holdReasons.map((r) => reasonLook(r).label).join(', ')} · ${statusLook(c.status).label}`,
        link: '/cases/' + c.caseId,
      }));
    return [...pages, ...cases].slice(0, MAX_HITS);
  });

  protected focus(): void {
    this.open.set(true);
    this.loadCases();
  }

  protected close(): void {
    this.open.set(false);
    this.active.set(0);
  }

  protected go(hit: Hit): void {
    void this.router.navigateByUrl(hit.link);
    this.query.set('');
    this.close();
    this.box().nativeElement.blur();
  }

  protected onInputKey(event: KeyboardEvent): void {
    const last = this.hits().length - 1;
    if (event.key === 'ArrowDown') {
      this.active.update((i) => Math.min(i + 1, last));
      event.preventDefault();
    } else if (event.key === 'ArrowUp') {
      this.active.update((i) => Math.max(i - 1, 0));
      event.preventDefault();
    } else if (event.key === 'Enter') {
      const hit = this.hits()[this.active()];
      if (hit) {
        this.go(hit);
      }
    } else if (event.key === 'Escape') {
      this.close();
      this.box().nativeElement.blur();
    }
  }

  protected onGlobalKey(event: KeyboardEvent): void {
    const target = event.target as HTMLElement | null;
    const typing = !!target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName);
    const shortcut =
      (event.key === 'k' && (event.ctrlKey || event.metaKey)) || (event.key === '/' && !typing);
    if (shortcut) {
      event.preventDefault();
      this.box().nativeElement.focus();
    }
  }

  private loadCases(): void {
    const user = this.currentUser.user();
    const reviews = !!user && (user.roles.includes('analyst') || user.roles.includes('supervisor'));
    if (this.loaded || !reviews) {
      return;
    }
    this.loaded = true;
    const params = new HttpParams().set('page', 0).set('size', 200);
    this.http.get<QueuePage>('/api/v1/cases', { params }).subscribe({
      next: (p) => this.cases.set(p.items),
      error: () => (this.loaded = false),
    });
  }
}
