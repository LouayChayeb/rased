import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { PendingApproval } from '../alerts/cases-api';
import { CurrentUser, User } from '../auth/current-user';
import { Approvals } from './approvals';

describe('Approvals', () => {
  let http: HttpTestingController;
  const user = signal<User | null>({ name: 'supervisor2', roles: ['supervisor'] });

  const approval = (id: string, maker: string): PendingApproval => ({
    approvalId: id,
    caseId: 'c-' + id,
    paymentId: 'p-' + id,
    proposed: 'ESCALATE',
    maker,
    makerComment: 'Birth year matches.',
    riskScore: '0.9500',
    holdReasons: ['SANCTIONS_MATCH'],
    requestedAt: '2026-12-14T10:00:00Z',
  });

  async function render(items: PendingApproval[]): Promise<HTMLElement> {
    await TestBed.configureTestingModule({
      imports: [Approvals],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: CurrentUser, useValue: { user } },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Approvals);
    fixture.detectChanges();
    http.expectOne('/api/v1/approvals').flush(items);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it("shows another person's proposal with buttons, and one's own without", async () => {
    const view = await render([approval('a1', 'analyst1'), approval('a2', 'supervisor2')]);
    const cards = view.querySelectorAll('article');

    expect(cards[0].textContent).toContain('analyst1');
    expect(cards[0].textContent).toContain('Birth year matches.');
    expect(cards[0].querySelectorAll('button').length).toBe(2);
    expect(cards[1].querySelectorAll('button').length).toBe(0);
    expect(cards[1].textContent).toContain('another supervisor must decide');
  });

  it('approves with a comment', async () => {
    const view = await render([approval('a1', 'analyst1')]);
    const box = view.querySelector('textarea')!;
    box.value = 'Agreed.';
    box.dispatchEvent(new Event('input'));

    view.querySelector<HTMLButtonElement>('button.btn-success')!.click();
    const post = http.expectOne('/api/v1/approvals/a1');

    expect(post.request.body).toEqual({ result: 'APPROVE', comment: 'Agreed.' });
  });

  it('says when nothing waits', async () => {
    const view = await render([]);

    expect(view.textContent).toContain('Nothing waits');
  });
});
