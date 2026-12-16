import { LOCALE_ID, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { CurrentUser, User } from './auth/current-user';
import { Pulse } from './shared/pulse';

describe('App', () => {
  const user = signal<User | null>(null);
  const logout = vi.fn();
  const pulse = {
    openAlerts: signal<number | null>(null),
    waitingApprovals: signal<number | null>(null),
    listsInUse: signal(null),
  };

  beforeEach(async () => {
    user.set(null);
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter([]),
        { provide: CurrentUser, useValue: { user, logout, hasRole: () => false } },
        { provide: Pulse, useValue: pulse },
      ],
    }).compileComponents();
  });

  it('shows the brand, and no user while signed out', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.querySelector('.brand')?.textContent).toContain('Rased');
    expect(page.querySelector('.who')).toBeNull();
    expect(page.querySelector('button.logout')).toBeNull();
  });

  it('shows who is signed in with their roles, and logs out', async () => {
    user.set({ name: 'analyst1', roles: ['analyst'] });
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.querySelector('.name')?.textContent).toBe('analyst1');
    expect(page.querySelector('.roles')?.textContent).toBe('analyst');
    page.querySelector<HTMLButtonElement>('button.logout')?.click();
    expect(logout).toHaveBeenCalled();
  });

  it('offers the other language at the same screen (AC-US-16.2)', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const link = (fixture.nativeElement as HTMLElement).querySelector<HTMLAnchorElement>('a.lang');

    expect(link?.textContent?.trim()).toBe('Français');
    expect(link?.getAttribute('href')).toBe('/fr/');
    expect(link?.getAttribute('lang')).toBe('fr');
  });

  it('offers English when the app runs in French', async () => {
    TestBed.overrideProvider(LOCALE_ID, { useValue: 'fr' });
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const link = (fixture.nativeElement as HTMLElement).querySelector<HTMLAnchorElement>('a.lang');

    expect(link?.textContent?.trim()).toBe('English');
    expect(link?.getAttribute('href')).toBe('/en/');
  });
});
