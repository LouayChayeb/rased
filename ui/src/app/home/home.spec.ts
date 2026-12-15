import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CurrentUser, Role, User } from '../auth/current-user';
import { Home } from './home';
import { Pulse } from '../shared/pulse';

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
        { provide: CurrentUser, useValue: fake },
        {
          provide: Pulse,
          useValue: {
            openAlerts: signal(3),
            waitingApprovals: signal(1),
            listsInUse: signal(null),
          },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Home);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows an analyst the alert queue but not admin screens', async () => {
    const page = await render({ name: 'analyst1', roles: ['analyst'] });

    expect(page.textContent).toContain('Alert queue');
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
