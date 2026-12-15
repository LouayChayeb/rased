import { Component, computed, inject, LOCALE_ID } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { CurrentUser, Role } from './auth/current-user';
import { Icon, IconName } from './ui/icon';

interface NavItem {
  readonly path: string;
  readonly label: string;
  readonly icon: IconName;
  readonly roles: readonly Role[];
}

/**
 * The shell: top bar with the screens the user's role opens, the language switch, the user and
 * log out. Each language is its own build (Angular i18n), served under /en/ and /fr/, so switching
 * language loads the other build at the same screen; the data doesn't change (AC-US-16.2).
 */
@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly currentUser = inject(CurrentUser);
  private readonly router = inject(Router);
  private readonly locale = inject(LOCALE_ID);

  private readonly items: readonly NavItem[] = [
    {
      path: '/alerts',
      label: $localize`:@@nav.alerts:Alerts`,
      icon: 'inbox',
      roles: ['analyst', 'supervisor'],
    },
    {
      path: '/approvals',
      label: $localize`:@@nav.approvals:Second approval`,
      icon: 'users',
      roles: ['supervisor'],
    },
    {
      path: '/admin',
      label: $localize`:@@nav.admin:Lists & audit`,
      icon: 'database',
      roles: ['admin'],
    },
  ];

  /** Menu entries for the signed-in user's roles; the API still checks every call. */
  protected readonly nav = computed(() => {
    const roles = this.currentUser.user()?.roles ?? [];
    return this.items.filter((i) => i.roles.some((r) => roles.includes(r)));
  });

  protected readonly initial = computed(
    () => this.currentUser.user()?.name.slice(0, 1).toUpperCase() ?? '',
  );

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
