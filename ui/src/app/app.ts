import { Component, computed, inject, LOCALE_ID } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { CurrentUser } from './auth/current-user';
import { Icon } from './shared/icon';
import { Pulse } from './shared/pulse';
import { Toasts } from './shared/toasts';
import { GROUP_LABELS, NavGroup, navByPath, navFor } from './shell/nav';
import { ShellPrefs } from './shell/prefs';
import { GlobalSearch } from './shell/search';

/**
 * The shell, the same on every screen: the menu on the left (grouped, only what the user's role
 * opens, collapsible, remembered), the top bar (where you are, search, environment, language,
 * approvals bell) and the workspace. Each language is its own build (Angular i18n) under /en/
 * and /fr/, so switching language loads the other build at the same screen (AC-US-16.2).
 */
@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon, GlobalSearch, Toasts],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly currentUser = inject(CurrentUser);
  protected readonly pulse = inject(Pulse);
  private readonly router = inject(Router);
  private readonly locale = inject(LOCALE_ID);

  private readonly prefs = inject(ShellPrefs);
  protected readonly collapsed = this.prefs.collapsed;
  private readonly url = toSignal(
    this.router.events.pipe(
      filter((e): e is NavigationEnd => e instanceof NavigationEnd),
      map((e) => e.urlAfterRedirects),
    ),
    { initialValue: this.router.url },
  );
  protected readonly current = computed(() => navByPath(this.url()));

  protected readonly groups = computed(() => {
    const items = navFor(this.currentUser.user()?.roles ?? []);
    return (['workspace', 'intelligence', 'governance'] as const)
      .map((group) => ({
        group,
        label: GROUP_LABELS[group],
        items: items.filter((i) => i.group === group),
      }))
      .filter((g) => g.items.length > 0);
  });

  /** Where this UI runs, so nobody mistakes a test system for production. */
  protected readonly environment = ['localhost', '127.0.0.1'].includes(location.hostname)
    ? 'LOCAL'
    : location.hostname.split('.')[0].toUpperCase();
  protected readonly envTitle = $localize`:@@app.environment:Environment`;

  protected groupLabel(group: NavGroup): string {
    return GROUP_LABELS[group];
  }

  /** Live counts next to menu items, only where the number is real. */
  protected badge(path: string): number | null {
    if (path === '/alerts') {
      return this.pulse.openAlerts();
    }
    if (path === '/approvals') {
      return this.pulse.waitingApprovals();
    }
    return null;
  }

  protected toggleSidebar(): void {
    this.prefs.setCollapsed(!this.collapsed());
  }

  /** The other language: its code, its name in that language, and the same screen in it. */
  protected otherLanguage(): { code: string; name: string; href: string } {
    const french = this.locale.startsWith('fr');
    const code = french ? 'en' : 'fr';
    return {
      code,
      name: french ? 'English' : 'Français',
      href: `/${code}${this.router.url}`,
    };
  }
}
