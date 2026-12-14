import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { CurrentUser, User } from './auth/current-user';

describe('App', () => {
  const user = signal<User | null>(null);
  const logout = vi.fn();

  beforeEach(async () => {
    user.set(null);
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), { provide: CurrentUser, useValue: { user, logout } }],
    }).compileComponents();
  });

  it('shows the brand, and no user while signed out', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.querySelector('.brand')?.textContent).toContain('Rased');
    expect(page.querySelector('.who')).toBeNull();
    expect(page.querySelector('button')).toBeNull();
  });

  it('shows who is signed in with their roles, and logs out', async () => {
    user.set({ name: 'analyst1', roles: ['analyst'] });
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.querySelector('.name')?.textContent).toBe('analyst1');
    expect(page.querySelector('.roles')?.textContent).toBe('analyst');
    page.querySelector('button')?.click();
    expect(logout).toHaveBeenCalled();
  });
});
