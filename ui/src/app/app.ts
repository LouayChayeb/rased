import { Component, DOCUMENT, inject, LOCALE_ID, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { CurrentUser } from './auth/current-user';
import { Icon } from './shared/icon';
import { Pulse } from './shared/pulse';

type Theme = 'dark' | 'light';
const THEME_KEY = 'rased.theme';

/**
 * The shell: the menu (only the screens the user's role opens, with live counts), the language
 * switch, the light/dark switch, who is signed in, and log out. Each language is its own build
 * (Angular i18n), served under /en/ and /fr/, so switching language loads the other build at the
 * same screen; the data comes from the same API and doesn't change (AC-US-16.2).
 */
@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly currentUser = inject(CurrentUser);
  protected readonly pulse = inject(Pulse);
  private readonly router = inject(Router);
  private readonly locale = inject(LOCALE_ID);
  private readonly document = inject(DOCUMENT);

  protected readonly lightLabel = $localize`:@@app.lightTheme:Light theme`;
  protected readonly darkLabel = $localize`:@@app.darkTheme:Dark theme`;
  protected readonly theme = signal<Theme>(this.savedTheme());

  constructor() {
    this.applyTheme();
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

  protected toggleTheme(): void {
    this.theme.update((t) => (t === 'dark' ? 'light' : 'dark'));
    try {
      localStorage.setItem(THEME_KEY, this.theme());
    } catch {
      // private mode: the choice lasts for this page only
    }
    this.applyTheme();
  }

  private applyTheme(): void {
    this.document.documentElement.dataset['theme'] = this.theme();
  }

  private savedTheme(): Theme {
    try {
      return localStorage.getItem(THEME_KEY) === 'light' ? 'light' : 'dark';
    } catch {
      return 'dark';
    }
  }
}
