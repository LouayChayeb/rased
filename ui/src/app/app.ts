import { Component, inject, LOCALE_ID } from '@angular/core';
import { Router, RouterOutlet } from '@angular/router';
import { CurrentUser } from './auth/current-user';

/**
 * The shell: top bar with the user, the language switch and log out. Each language is its own
 * build (Angular i18n), served under /en/ and /fr/, so switching language loads the other build
 * at the same screen; the data comes from the same API and doesn't change (AC-US-16.2).
 */
@Component({
  imports: [RouterOutlet],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly currentUser = inject(CurrentUser);
  private readonly router = inject(Router);
  private readonly locale = inject(LOCALE_ID);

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
