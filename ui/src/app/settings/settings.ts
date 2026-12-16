import { Component, inject, LOCALE_ID } from '@angular/core';
import { Router } from '@angular/router';
import { authConfig } from '../auth/auth.config';
import { CurrentUser } from '../auth/current-user';
import { ShellPrefs } from '../shell/prefs';
import { Icon } from '../shared/icon';
import { PageHeader } from '../shared/ui';

/**
 * Settings that belong to this browser: language and the menu. Account, roles and password are
 * managed in Keycloak; this screen shows them and links there. Nothing here changes how Rased
 * screens payments.
 */
@Component({
  selector: 'app-settings',
  imports: [Icon, PageHeader],
  template: `<div class="page narrow">
    <app-page-header
      i18n-heading="@@settings.title"
      heading="Settings"
      i18n-subtitle="@@settings.subtitle"
      subtitle="Preferences for this browser"
    />

    <section class="panel">
      <div class="panel-head">
        <app-icon name="user" />
        <h2 i18n="@@settings.account">Account</h2>
      </div>
      <dl class="kv panel-body">
        <dt i18n="@@settings.user">User</dt>
        <dd>{{ currentUser.user()?.name }}</dd>
        <dt i18n="@@settings.roles">Roles</dt>
        <dd class="badges">
          @for (r of currentUser.user()?.roles ?? []; track r) {
            <span class="badge" data-tone="info">{{ r }}</span>
          } @empty {
            <span class="dim" i18n="@@settings.noRole"
              >No Rased role yet. Ask an administrator.</span
            >
          }
        </dd>
        <dt i18n="@@settings.password">Password</dt>
        <dd>
          <a [href]="accountUrl" target="_blank" rel="noopener" i18n="@@settings.manage"
            >Manage in Keycloak</a
          >
        </dd>
      </dl>
    </section>

    <section class="panel">
      <div class="panel-head">
        <app-icon name="globe" />
        <h2 i18n="@@settings.display">Display</h2>
      </div>
      <div class="panel-body grid">
        <div class="field">
          <label for="lang" i18n="@@settings.language">Language</label>
          <select id="lang" [value]="lang" (change)="switchLanguage($any($event.target).value)">
            <option value="en">English</option>
            <option value="fr">Français</option>
          </select>
        </div>
        <div class="field">
          <label for="menu" i18n="@@settings.menu">Menu</label>
          <select
            id="menu"
            [value]="collapsed() ? 'icons' : 'full'"
            (change)="setMenu($any($event.target).value)"
          >
            <option value="full" i18n="@@settings.menuFull">Icons and labels</option>
            <option value="icons" i18n="@@settings.menuIcons">Icons only</option>
          </select>
        </div>
        <p class="dim small">
          <app-icon name="clock" /><ng-container i18n="@@settings.time"
            >Times are shown in this computer's time zone ({{ zone }}); the server stores them in
            UTC.</ng-container
          >
        </p>
      </div>
    </section>
  </div>`,
  styles: `
    .narrow {
      max-width: 760px;
    }
    .grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 16px;
    }
    .grid p {
      grid-column: 1 / -1;
      display: flex;
      align-items: center;
      gap: 6px;
    }
    .small {
      font-size: 12px;
    }
    .panel-head app-icon {
      color: var(--text-2);
    }
  `,
})
export class Settings {
  protected readonly currentUser = inject(CurrentUser);
  private readonly router = inject(Router);
  protected readonly lang = inject(LOCALE_ID).startsWith('fr') ? 'fr' : 'en';
  protected readonly zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  protected readonly accountUrl = `${(authConfig.config as { authority: string }).authority}/account`;
  private readonly prefs = inject(ShellPrefs);
  protected readonly collapsed = this.prefs.collapsed;

  protected switchLanguage(code: string): void {
    if (code !== this.lang) {
      location.href = `/${code}${this.router.url}`;
    }
  }

  protected setMenu(value: string): void {
    this.prefs.setCollapsed(value === 'icons');
  }
}
