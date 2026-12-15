import { signal } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CurrentUser, Role, User } from '../auth/current-user';
import { Home } from './home';

describe('Home', () => {
  const user = signal<User | null>(null);
  const fake = {
    user,
    hasRole: (r: Role) => user()?.roles.includes(r) ?? false,
  };

  async function render(u: User | null): Promise<HTMLElement> {
    user.set(u);
    await TestBed.configureTestingModule({
      imports: [Home],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: CurrentUser, useValue: fake },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Home);
    fixture.detectChanges();
    // Answer the live counts so the page settles: the queue, then lists for an admin.
    for (const req of TestBed.inject(HttpTestingController).match(() => true)) {
      req.flush(
        req.request.url === '/api/v1/cases' ? { items: [], page: 0, size: 1, total: 7 } : [],
      );
    }
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows an analyst the alert queue but not admin screens', async () => {
    const page = await render({ name: 'analyst1', roles: ['analyst'] });

    expect(page.textContent).toContain('Alert queue');
    expect(page.querySelector('.tile-value')?.textContent).toBe('7');
    expect(page.textContent).not.toContain('Approvals');
    expect(page.textContent).not.toContain('Administration');
  });

  it('shows an admin only the admin screens (no case content)', async () => {
    const page = await render({ name: 'admin1', roles: ['admin'] });

    expect(page.textContent).toContain('Administration');
    expect(page.querySelector('a[href="/admin"]')).not.toBeNull();
    expect(page.textContent).not.toContain('Alert queue');
  });

  it('tells a user without a role to ask for one', async () => {
    const page = await render({ name: 'nobody', roles: [] });

    expect(page.textContent).toContain('no Rased role');
  });
});
